package dev.jdtech.jellyfin.device

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.nsd.DiscoveryRequest
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.ext.SdkExtensions
import dev.jdtech.jellyfin.application.profiles.port.HouseholdPeerDiscovery
import dev.jdtech.jellyfin.application.profiles.service.HouseholdNsdContract
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.uuid.Uuid
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Android DNS-SD adapter. The picker grant is kept scoped to one selected service.
 * Advertising is separately permission-gated and is only started by the foreground
 * panel after its bounded sync listener has bound.
 */
class HouseholdNsdDiscoveryImpl(context: Context) : HouseholdPeerDiscovery {
    private val app = context.applicationContext
    private val nsd = requireNotNull(app.getSystemService(NsdManager::class.java))
    private val connectivity = requireNotNull(app.getSystemService(ConnectivityManager::class.java))
    private val wifi = app.getSystemService(WifiManager::class.java)
    private val preferences = app.getSharedPreferences("household-auto-sync", Context.MODE_PRIVATE)
    private val enabled = kotlinx.coroutines.flow.MutableStateFlow(preferences.getBoolean("enabled", false))
    override val automaticEnabled: kotlinx.coroutines.flow.StateFlow<Boolean> = enabled
    override fun setAutomaticEnabled(enabled: Boolean) {
        preferences.edit().putBoolean("enabled", enabled).apply()
        this.enabled.value = enabled
    }

    private data class Selected(
        val info: AtomicReference<NsdServiceInfo>,
        val callback: NsdManager.ServiceInfoCallback?,
        val lost: AtomicBoolean = AtomicBoolean(false),
        val legacyNetwork: Network? = null,
    )

    private val selected = ConcurrentHashMap<String, Selected>()
    @Volatile private var discoveryListener: NsdManager.DiscoveryListener? = null
    @Volatile private var registrationListener: NsdManager.RegistrationListener? = null
    @Volatile private var localNetwork: Network? = null
    @Volatile private var localAddress: String? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var multicastLeaseCount = 0
    @Volatile private var advertisementMulticastLease = false

    override fun hasLocalNetworkPermission(): Boolean =
        Build.VERSION.SDK_INT < 37 ||
            app.checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED

    private fun lanFingerprint(): Pair<Boolean, Set<Pair<Network, String>>> {
        val links = connectivity.allNetworks.flatMap { network ->
            val caps = connectivity.getNetworkCapabilities(network) ?: return@flatMap emptyList()
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ||
                (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                 !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))) return@flatMap emptyList()
            connectivity.getLinkProperties(network)?.linkAddresses.orEmpty()
                .filter { it.address is Inet4Address }
                .map { network to it.toString() }
        }.toSet()
        return hasLocalNetworkPermission() to links
    }

    override suspend fun awaitNetworkInvalidation() {
        val initial = lanFingerprint()
        val changes = Channel<Unit>(Channel.CONFLATED)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { changes.trySend(Unit) }
            override fun onLost(network: Network) { changes.trySend(Unit) }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { changes.trySend(Unit) }
            override fun onLinkPropertiesChanged(network: Network, links: LinkProperties) { changes.trySend(Unit) }
        }
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
            .build()
        try {
            connectivity.registerNetworkCallback(request, callback)
            while (currentCoroutineContext().isActive) {
                // Permission metadata only, no traffic. Also wakes on OS network callbacks.
                withTimeoutOrNull(2_000L) { changes.receive() }
                if (lanFingerprint() != initial) return
                for (service in selected.values.toList()) {
                    if (service.lost.get()) return
                    if (Build.VERSION.SDK_INT >= 37) {
                        val permitted = withTimeoutOrNull(1_000L) {
                            try {
                                verifySelectedServicePermission(service.info.get())
                                true
                            } catch (e: SecurityException) {
                                false
                            }
                        }
                        if (permitted != true) return
                    }
                }
            }
        } finally {
            runCatching { connectivity.unregisterNetworkCallback(callback) }
            changes.close()
        }
    }

    override fun localIpv4(): String {
        val endpoint = findLocalNetwork()
        localNetwork = endpoint.first
        localAddress = endpoint.second
        return endpoint.second
    }

    private fun findLocalNetwork(): Pair<Network, String> {
        val networks = listOfNotNull(connectivity.activeNetwork) + connectivity.allNetworks
        for (network in networks.distinct()) {
            val capabilities = connectivity.getNetworkCapabilities(network) ?: continue
            if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
            if (!capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) continue
            val address = connectivity.getLinkProperties(network)?.privateIpv4() ?: continue
            return network to address
        }
        throw IllegalStateException("Aynı yerel ağa bağlı Wi-Fi/Ethernet bulunamadı.")
    }

    private fun LinkProperties.privateIpv4(): String? =
        linkAddresses.asSequence().map { it.address }.filterIsInstance<Inet4Address>()
            .mapNotNull { it.hostAddress }
            .firstOrNull(HouseholdNsdContract::isPrivateIpv4)

    override suspend fun advertise(port: Int, expectedLocalIpv4: String) {
        require(hasLocalNetworkPermission()) { "ACCESS_LOCAL_NETWORK izni gerekli." }
        require(HouseholdNsdContract.isValidPort(port))
        val endpoint = findLocalNetwork()
        require(endpoint.second == expectedLocalIpv4) {
            "Yerel ağ değişti; dinleyiciyi yeniden açın."
        }
        localNetwork = endpoint.first
        localAddress = endpoint.second
        stopAdvertising()
        localNetwork = endpoint.first
        localAddress = endpoint.second
        advertisementMulticastLease = acquireMulticastLease(endpoint.first)

        try {
        withTimeout(10_000) {
            suspendCancellableCoroutine<Unit> { continuation ->
                val info = NsdServiceInfo().apply {
                    serviceName = HouseholdNsdContract.SERVICE_NAME
                    serviceType = HouseholdNsdContract.SERVICE_TYPE
                    setPort(port)
                    setAttribute(HouseholdNsdContract.TXT_FRIENDLY_NAME, HouseholdNsdContract.SERVICE_NAME.encodeToByteArray())
                    setAttribute(HouseholdNsdContract.TXT_PROTOCOL_VERSION, HouseholdNsdContract.PROTOCOL_VERSION.encodeToByteArray())
                    if (Build.VERSION.SDK_INT >= 33) setNetwork(endpoint.first)
                }
                val listener = object : NsdManager.RegistrationListener {
                    override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                        if (registrationListener === this && continuation.isActive) continuation.resume(Unit)
                        else runCatching { nsd.unregisterService(this) }
                    }
                    override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                        if (continuation.isActive) continuation.resumeWithException(
                            IllegalStateException("eRKVISION DNS-SD ilanı başarısız: $errorCode")
                        )
                    }
                    override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
                    override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
                }
                registrationListener = listener
                try {
                    nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
                } catch (e: Exception) {
                    registrationListener = null
                    if (continuation.isActive) continuation.resumeWithException(e)
                }
                continuation.invokeOnCancellation {
                    if (registrationListener === listener) stopAdvertising()
                }
            }
        }
        } catch (e: Throwable) {
            stopAdvertising()
            throw e
        }
    }

    override suspend fun discover(): HouseholdPeerDiscovery.Peer? = discoverInternal(true)

    override suspend fun discoverApproved(): HouseholdPeerDiscovery.Peer? = discoverInternal(false)

    private suspend fun discoverInternal(showPicker: Boolean): HouseholdPeerDiscovery.Peer? {
        stopDiscovery()
        return try {
            withTimeout(if (showPicker) 45_000L else 8_000L) {
                if (Build.VERSION.SDK_INT >= 37) discoverWithPicker(showPicker) else discoverLegacy()
            }
        } catch (e: Throwable) {
            stopDiscovery()
            throw e
        }
    }

    private suspend fun discoverWithPicker(showPicker: Boolean): HouseholdPeerDiscovery.Peer? {
        val found = kotlinx.coroutines.CompletableDeferred<NsdServiceInfo?>()
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (discoveryListener !== this) return
                found.complete(serviceInfo)
                runCatching { nsd.stopServiceDiscovery(this) }
            }
            override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
            override fun onDiscoveryStopped(serviceType: String) {
                // Browsing stops as soon as a candidate is found; allow async resolution to finish.
                if (!found.isCompleted) found.complete(null)
            }
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                found.completeExceptionally(
                    SecurityException("Android NSD seçicisi başlatılamadı: $errorCode")
                )
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }
        discoveryListener = listener
        try {
            val request = DiscoveryRequest.Builder(HouseholdNsdContract.SERVICE_TYPE)
                .setFlags(if (showPicker) DiscoveryRequest.FLAG_SHOW_PICKER else DiscoveryRequest.FLAG_USER_APPROVED_ONLY)
                .setDisplayNameAttribute(HouseholdNsdContract.TXT_FRIENDLY_NAME)
                .build()
            nsd.discoverServices(request, app.mainExecutor, listener)
            val raw = found.await() ?: return null
            return resolvePickerSelection(raw)
        } finally {
            runCatching { nsd.stopServiceDiscovery(listener) }
            if (discoveryListener === listener) discoveryListener = null
        }
    }

    private suspend fun resolvePickerSelection(raw: NsdServiceInfo): HouseholdPeerDiscovery.Peer =
        suspendCancellableCoroutine { continuation ->
            val handle = Uuid.random().toString()
            val latest = AtomicReference(raw)
            val completed = AtomicBoolean(false)
            val callback = object : NsdManager.ServiceInfoCallback {
                override fun onServiceUpdated(serviceInfo: NsdServiceInfo) {
                    latest.set(serviceInfo)
                    selected[handle]?.info?.set(serviceInfo)
                    if (completed.get()) return
                    if (!isCompatible(serviceInfo)) {
                        completePicker(continuation, completed, Result.failure(
                            SecurityException("Seçilen hizmet eRKVISION protokolüyle uyumlu değil.")
                        ))
                        return
                    }
                    val address = serviceInfo.privateIpv4Address()
                    if (address == null || !HouseholdNsdContract.isValidPort(serviceInfo.port)) {
                        completePicker(continuation, completed, Result.failure(
                            IllegalStateException("Seçilen eRKVISION cihazının özel IPv4 adresi yok.")
                        ))
                        return
                    }
                    completePicker(
                        continuation,
                        completed,
                        Result.success(HouseholdPeerDiscovery.Peer(
                            handle, serviceInfo.serviceName, address, serviceInfo.port
                        ))
                    )
                }
                override fun onServiceLost() {
                    selected[handle]?.lost?.set(true)
                }
                override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                    completePicker(continuation, completed, Result.failure(
                        SecurityException("Seçilen cihaz erişim izni vermedi veya çözümlenemedi: $errorCode")
                    ))
                }
                override fun onServiceInfoCallbackUnregistered() {
                    selected[handle]?.lost?.set(true)
                }
            }
            // Put the handle in the map before registering: callbacks may arrive immediately.
            selected[handle] = Selected(latest, callback)
            try {
                nsd.checkPermissionForService(raw.serviceName, raw.serviceType, app.mainExecutor) { result ->
                    if (!continuation.isActive || completed.get()) return@checkPermissionForService
                    if (result != NsdManager.SERVICE_PERMISSION_GRANTED) {
                        completePicker(continuation, completed, Result.failure(
                            SecurityException("Android bu eRKVISION cihazı için NSD seçici iznini vermedi.")
                        ))
                    } else {
                        try {
                            nsd.registerServiceInfoCallback(raw, app.mainExecutor, callback)
                        } catch (e: Exception) {
                            completePicker(continuation, completed, Result.failure(e))
                        }
                    }
                }
            } catch (e: Exception) {
                completePicker(continuation, completed, Result.failure(e))
            }
            continuation.invokeOnCancellation {
                selected.remove(handle)
                runCatching { nsd.unregisterServiceInfoCallback(callback) }
            }
        }

    private fun completePicker(
        continuation: kotlin.coroutines.Continuation<HouseholdPeerDiscovery.Peer>,
        completed: AtomicBoolean,
        result: Result<HouseholdPeerDiscovery.Peer>,
    ) {
        if (completed.compareAndSet(false, true)) continuation.resumeWith(result)
    }

    private suspend fun discoverLegacy(): HouseholdPeerDiscovery.Peer? {
        val network = findLocalNetwork().first
        val multicastLease = acquireMulticastLease(network)
        val found = kotlinx.coroutines.CompletableDeferred<HouseholdPeerDiscovery.Peer?>()
        val resolving = AtomicBoolean(false)
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (discoveryListener !== this || !found.isActive) return
                if (!serviceInfo.serviceName.startsWith(HouseholdNsdContract.SERVICE_NAME, ignoreCase = true)) return
                if (!resolving.compareAndSet(false, true)) return
                runCatching { nsd.stopServiceDiscovery(this) }
                val listenerForResolve = this
                val resolve = object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                        found.completeExceptionally(IllegalStateException("eRKVISION DNS-SD çözümleme hatası: $errorCode"))
                    }
                    override fun onServiceResolved(info: NsdServiceInfo) {
                        if (discoveryListener !== listenerForResolve || !found.isActive) return
                        if (!isCompatible(info)) {
                            found.completeExceptionally(SecurityException("Keşfedilen hizmet eRKVISION protokolüyle uyumlu değil."))
                            return
                        }
                        val address = info.privateIpv4Address()
                        if (address == null || !HouseholdNsdContract.isValidPort(info.port)) {
                            found.completeExceptionally(IllegalStateException("Keşfedilen cihazın özel IPv4 adresi yok."))
                            return
                        }
                        val handle = Uuid.random().toString()
                        selected[handle] = Selected(AtomicReference(info), null, legacyNetwork = network)
                        found.complete(HouseholdPeerDiscovery.Peer(handle, info.serviceName, address, info.port))
                    }
                }
                try {
                    if (Build.VERSION.SDK_INT >= 33) nsd.resolveService(serviceInfo, app.mainExecutor, resolve)
                    else @Suppress("DEPRECATION") nsd.resolveService(serviceInfo, resolve)
                } catch (e: Exception) {
                    found.completeExceptionally(e)
                }
            }
            override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
            override fun onDiscoveryStopped(serviceType: String) {
                if (!resolving.get() && !found.isCompleted) found.complete(null)
            }
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                found.completeExceptionally(IllegalStateException("DNS-SD taraması başlatılamadı: $errorCode"))
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }
        discoveryListener = listener
        return try {
            if (Build.VERSION.SDK_INT >= 33) {
                nsd.discoverServices(HouseholdNsdContract.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, network, app.mainExecutor, listener)
            } else {
                nsd.discoverServices(HouseholdNsdContract.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
            }
            found.await()
        } finally {
            runCatching { nsd.stopServiceDiscovery(listener) }
            if (discoveryListener === listener) discoveryListener = null
            if (multicastLease) releaseMulticastLease()
        }
    }

    private suspend fun verifySelectedServicePermission(info: NsdServiceInfo) {
        if (Build.VERSION.SDK_INT < 37) return
        suspendCancellableCoroutine<Unit> { continuation ->
            try {
                nsd.checkPermissionForService(info.serviceName, info.serviceType, app.mainExecutor) { result ->
                    if (!continuation.isActive) return@checkPermissionForService
                    if (result == NsdManager.SERVICE_PERMISSION_GRANTED) {
                        continuation.resume(Unit)
                    } else {
                        continuation.resumeWith(Result.failure(
                            SecurityException("Android bu seçilmiş eRKVISION hizmetinin iznini geri aldı.")
                        ))
                    }
                }
            } catch (e: Exception) {
                if (continuation.isActive) continuation.resumeWith(Result.failure(e))
            }
        }
    }

    override suspend fun openSocket(peer: HouseholdPeerDiscovery.Peer): Socket {
        // Keep ownership across the cancellable dispatcher handoff.
        val owned = AtomicReference<Socket?>(null)
        try {
            return withContext(Dispatchers.IO) {
        val selectedService = selected[peer.handle] ?: error("NSD seçimi sona erdi; cihazı yeniden keşfedin.")
        check(!selectedService.lost.get()) { "eRKVISION hizmeti ağdan ayrıldı." }
        val info = selectedService.info.get()
        verifySelectedServicePermission(info)
        check(!selectedService.lost.get()) { "eRKVISION hizmeti ağdan ayrıldı." }
        check(isCompatible(info)) { "Seçilen NSD hizmeti artık eRKVISION uyumlu değil." }
        val address = info.privateIpv4Address() ?: error("Seçilen cihazın güncel özel IPv4 adresi bulunamadı.")
        val network = if (Build.VERSION.SDK_INT >= 33) info.network else null
        if (Build.VERSION.SDK_INT >= 37) requireNotNull(network) {
            "Android 17 seçilen hizmetin Network bilgisini vermedi; varsayılan ağa geri düşülmedi."
        }
        require(HouseholdNsdContract.isValidPort(info.port)) { "Geçersiz NSD bağlantı noktası." }
        val lan = network ?: selectedService.legacyNetwork
            ?: error("Keşfedilen hizmetin yerel ağı bulunamadı.")
        val caps = connectivity.getNetworkCapabilities(lan) ?: error("Seçilen ağ artık bağlı değil.")
        require(!caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
            (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))) {
            "Yalnızca yerel Wi-Fi/Ethernet bağlantısı kullanılabilir."
        }
        val links = connectivity.getLinkProperties(lan)?.linkAddresses.orEmpty()
        require(links.any {
            val local = it.address.hostAddress
            it.address is Inet4Address && local != null &&
                HouseholdNsdContract.isOnLinkIpv4(address, local, it.prefixLength)
        }) { "Seçilen cihaz aynı yerel IPv4 bağlantısında değil." }
        val socket = lan.socketFactory.createSocket()
        owned.set(socket)
        socket.connect(InetSocketAddress(Inet4Address.getByName(address), info.port), 3000)
        socket.soTimeout = 5000
        socket
            }
        } catch (e: Throwable) {
            owned.get()?.let { runCatching { it.close() } }
            throw e
        }
    }

    private fun isCompatible(info: NsdServiceInfo): Boolean =
        HouseholdNsdContract.isCompatible(info.serviceName, info.serviceType, info.attributes)

    private fun NsdServiceInfo.privateIpv4Address(): String? {
        val addresses = if (Build.VERSION.SDK_INT >= 34) hostAddresses else listOfNotNull(host)
        return addresses.filterIsInstance<Inet4Address>().mapNotNull { it.hostAddress }
            .firstOrNull(HouseholdNsdContract::isPrivateIpv4)
    }


    /**
     * Android 13 T extension 7+ manages foreground multicast reception itself.
     * Earlier Wi-Fi devices need a short-lived multicast lock for DNS-SD.
     */
    @Synchronized
    private fun acquireMulticastLease(network: Network): Boolean {
        val capabilities = connectivity.getNetworkCapabilities(network) ?: return false
        if (!capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return false
        val managedBySystem = Build.VERSION.SDK_INT >= 33 &&
            SdkExtensions.getExtensionVersion(Build.VERSION_CODES.TIRAMISU) >= 7
        if (managedBySystem) return false
        val manager = wifi ?: return false
        val lock = multicastLock ?: manager.createMulticastLock("eRKVISION:household-nsd").apply {
            setReferenceCounted(false)
        }.also { multicastLock = it }
        if (multicastLeaseCount == 0 && !lock.isHeld) lock.acquire()
        multicastLeaseCount++
        return true
    }

    @Synchronized
    private fun releaseMulticastLease() {
        if (multicastLeaseCount <= 0) return
        multicastLeaseCount--
        if (multicastLeaseCount == 0) {
            multicastLock?.let { lock -> if (lock.isHeld) lock.release() }
        }
    }

    override fun stopAdvertising() {
        registrationListener?.let { runCatching { nsd.unregisterService(it) } }
        registrationListener = null
        localNetwork = null
        localAddress = null
        if (advertisementMulticastLease) {
            advertisementMulticastLease = false
            releaseMulticastLease()
        }
    }

    override fun stopDiscovery() {
        discoveryListener?.let { runCatching { nsd.stopServiceDiscovery(it) } }
        discoveryListener = null
        selected.entries.toList().forEach { (_, value) ->
            value.callback?.let { callback -> runCatching { nsd.unregisterServiceInfoCallback(callback) } }
        }
        selected.clear()
    }
}
