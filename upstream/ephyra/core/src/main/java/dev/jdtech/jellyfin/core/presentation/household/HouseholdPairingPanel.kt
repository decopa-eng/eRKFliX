package dev.jdtech.jellyfin.core.presentation.household

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.res.stringResource
import dev.jdtech.jellyfin.core.R
import dev.jdtech.jellyfin.application.profiles.port.HouseholdPairingControls
import dev.jdtech.jellyfin.application.profiles.port.HouseholdPeerDiscovery
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdProfiles
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdViewingState
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Experimental explicit foreground pairing, not automatic background sync. */
@Composable
internal fun HouseholdPairingPanel(controls:HouseholdPairingControls,snapshot:HouseholdProfiles,
    parentBusy:Boolean,qrScanner:(@Composable (Boolean,(String)->Unit)->Unit)?,
    peerDiscovery:HouseholdPeerDiscovery?=null,discoveryMutex:Mutex?=null,
    onManualPairingOpen:(Boolean)->Unit={},onRefresh:()->Unit) {
    var open by remember {mutableStateOf(false)}
    var status by remember {mutableStateOf<HouseholdPairingControls.Status?>(null)}
    var busy by remember {mutableStateOf(false)}
    var failed by remember {mutableStateOf(false)}
    var delivered by remember {mutableStateOf<Int?>(null)}
    var confirmRevoke by remember {mutableStateOf(false)}
    var confirmRepair by remember {mutableStateOf(false)}
    var host by remember {mutableStateOf("")}
    var port by remember {mutableStateOf("48721")}
    var invitation by remember {mutableStateOf("")}
    var scanning by remember {mutableStateOf(false)}
    var offer by remember {mutableStateOf<HouseholdPairingControls.Offer?>(null)}
    var displayCode by remember {mutableStateOf("")}
    var job by remember {mutableStateOf<Job?>(null)}
    var selected by remember(snapshot.activeId){mutableStateOf<HouseholdViewingState?>(null)}
    var discoveredPeer by remember { mutableStateOf<HouseholdPeerDiscovery.Peer?>(null) }
    var automaticRole by remember { mutableStateOf<HouseholdPairingControls.AutomaticRole?>(null) }
    var enablingAutomatic by remember { mutableStateOf(false) }
    val automaticEnabled = peerDiscovery?.automaticEnabled?.collectAsState()?.value ?: false
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val profile=snapshot.profiles.firstOrNull{it.id==snapshot.activeId&&it.pin==null}
    val records=snapshot.viewing.filter{it.profileId==profile?.id&&it.media.provider=="local-document"}
    fun cancel(){
        scanning=false
        // Establish cancellation before closing the listener: close may wake a
        // blocking accept with an IOException, which is not a user-visible fault.
        job?.cancel();job=null
        offer?.close();offer=null
        displayCode="";invitation="";failed=false

        if(discoveredPeer!=null){peerDiscovery?.stopDiscovery();discoveredPeer=null}
    }
    fun closePanel(){cancel();confirmRepair=false;open=false;onManualPairingOpen(false)}
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    DisposableEffect(controls,lifecycle){
        val observer=LifecycleEventObserver{_,event->
            if(event==Lifecycle.Event.ON_PAUSE)scanning=false
            if(event==Lifecycle.Event.ON_STOP){closePanel()}
        }
        lifecycle.addObserver(observer)
        onDispose{lifecycle.removeObserver(observer);closePanel()}
    }
    fun run(action:suspend()->Unit){
        if(busy)return
        busy=true;failed=false;delivered=null
        job=scope.launch {
            try{
                if(discoveryMutex!=null) discoveryMutex.withLock { action() } else action()
                status=controls.status();onRefresh()
            }
            catch(e:TimeoutCancellationException){
                currentCoroutineContext().ensureActive()
                failed=true;status=runCatching{controls.status()}.getOrNull()
            }
            catch(e:CancellationException){throw e}
            catch(_:Exception){
                // A socket close racing with explicit cancellation is cancellation,
                // not a failed pairing. Active operations still report real failures.
                currentCoroutineContext().ensureActive()
                failed=true;status=runCatching{controls.status()}.getOrNull()
            }
            finally{offer?.close();offer=null;displayCode="";invitation="";busy=false}
        }
    }
    fun announceAndWait(){
        val discovery=peerDiscovery ?: return
        val local=runCatching { discovery.localIpv4() }.getOrElse { failed=true;return }
        host=local
        run {
            try {
                controls.acceptDiscoveredSync(local) { boundPort ->
                    port=boundPort.toString()
                    discovery.advertise(boundPort,local)
                }
            } finally {
                discovery.stopAdvertising()
            }
        }
    }
    val localPermissionLauncher=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted->
        if(enablingAutomatic){
            enablingAutomatic=false
            if(granted && open) peerDiscovery?.setAutomaticEnabled(true) else failed=true
        }else if(granted && open) announceAndWait() else failed=true
    }
    LaunchedEffect(open,status?.state,peerDiscovery){
        automaticRole=if(open&&status?.state==HouseholdPairingControls.State.ACTIVE) runCatching{controls.automaticRole()}.getOrNull() else null
    }
    TextButton(enabled=!parentBusy,onClick={onManualPairingOpen(true);open=true;run{status=controls.status()}}){Text(stringResource(R.string.erk_pair_open))}
    if(!open)return
    AlertDialog(onDismissRequest={if(!busy){closePanel()}},
        title={Text(stringResource(R.string.erk_pair_open))},
        properties=DialogProperties(securePolicy=SecureFlagPolicy.SecureOn),
        text={Column(Modifier.heightIn(max=480.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)){
            Text(stringResource(R.string.erk_pair_scope))
            if(failed)Text(stringResource(R.string.erk_pair_failed),color=MaterialTheme.colorScheme.error)
            if(busy)CircularProgressIndicator()
            if(scanning) qrScanner?.invoke(!busy&&selected!=null){invitation=it;scanning=false}
            else when(status?.state){
                HouseholdPairingControls.State.LOCAL_ONLY, HouseholdPairingControls.State.REVOKED -> {
                    val revoked=status?.state==HouseholdPairingControls.State.REVOKED
                    if(revoked && !confirmRepair) {
                        Text(stringResource(R.string.erk_pair_revoked))
                        Text(stringResource(R.string.erk_pair_repair_notice))
                        Button(enabled=!busy,onClick={
                            peerDiscovery?.setAutomaticEnabled(false)
                            confirmRepair=true
                        }){Text(stringResource(R.string.erk_pair_repair))}
                    } else {
                    Text(stringResource(if(revoked) R.string.erk_pair_repair_notice else R.string.erk_pair_none))
                    if(profile==null)Text(stringResource(R.string.erk_pair_pin))
                    for(record in records.take(100)){
                        TextButton(enabled=!busy,onClick={selected=record}){
                            Text((if(selected==record)"✓ " else "")+(record.displayTitle?:record.media.item.take(12)))
                        }
                    }
                    if(records.isEmpty())Text(stringResource(R.string.erk_pair_empty))
                    OutlinedTextField(host,{if(it.length<=15)host=it},label={Text(stringResource(R.string.erk_pair_local_ipv4))},enabled=!busy,singleLine=true)
                    OutlinedTextField(port,{if(it.length<=5&&it.all(Char::isDigit))port=it},label={Text(stringResource(R.string.erk_pair_port))},enabled=!busy,singleLine=true)
                    Button(enabled=!busy&&selected!=null&&host.isNotBlank()&&port.toIntOrNull()!=null,onClick={
                        val record=selected?:return@Button
                        run {
                            val session=controls.offer(record.profileId,record.media,host,port.toInt())
                            offer=session;displayCode=session.code;session.awaitConfirmed()
                        }
                    }){Text(stringResource(R.string.erk_pair_offer))}
                    if(displayCode.isNotEmpty()){
                        Text(stringResource(R.string.erk_pair_secret))
                        PairingQr(displayCode)
                        Text(displayCode,style=MaterialTheme.typography.bodySmall)
                    }
                    OutlinedTextField(invitation,{if(it.length<=170)invitation=it},label={Text(stringResource(R.string.erk_pair_code))},visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),enabled=!busy)
                    Button(enabled=!busy&&selected!=null&&invitation.length==170,onClick={
                        val record=selected?:return@Button
                        val code=invitation
                        run{controls.join(record.profileId,record.media,code)}
                    }){Text(stringResource(R.string.erk_pair_join))}
                    }
                }
                HouseholdPairingControls.State.ACTIVE -> {
                    Text(stringResource(R.string.erk_pair_active,status?.pending ?: 0))
                    Text(stringResource(R.string.erk_nsd_security_note))
                    if(peerDiscovery!=null && automaticRole!=null){
                        Text(stringResource(R.string.erk_auto_sync_notice))
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            Text(stringResource(R.string.erk_auto_sync_enable))
                            Switch(checked=automaticEnabled,enabled=!busy,onCheckedChange={ enable ->
                                if(!enable) peerDiscovery.setAutomaticEnabled(false)
                                else if(automaticRole==HouseholdPairingControls.AutomaticRole.ACCEPTOR && !peerDiscovery.hasLocalNetworkPermission()){
                                    enablingAutomatic=true
                                    localPermissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
                                }else peerDiscovery.setAutomaticEnabled(true)
                            })
                        }
                    }
                    when(automaticRole){
                        HouseholdPairingControls.AutomaticRole.INITIATOR -> {
                            Text(stringResource(R.string.erk_nsd_role_initiator))
                            if(peerDiscovery!=null){
                                Button(enabled=!busy,onClick={run{discoveredPeer=peerDiscovery.discover()}}){Text(stringResource(R.string.erk_nsd_discover))}
                                discoveredPeer?.let { peer ->
                                    Text(stringResource(R.string.erk_nsd_peer_found,peer.displayName,peer.address,peer.port))
                                    Button(enabled=!busy,onClick={
                                        run {
                                            var sent=0;var received=0;var rounds=0
                                            try {
                                                withTimeout(30_000L) {
                                                    while(rounds<32){
                                                        currentCoroutineContext().ensureActive()
                                                        val result=controls.sync(peerDiscovery.openSocket(peer))
                                                        rounds++
                                                        sent+=result.sent;received+=result.received
                                                        if(result.sent==0&&result.received==0)break
                                                    }
                                                }
                                                delivered=sent+received
                                            } finally {
                                                peerDiscovery.stopDiscovery()
                                                discoveredPeer=null
                                            }
                                        }
                                    }){Text(stringResource(R.string.erk_nsd_sync_selected))}
                                }
                            }
                        }
                        HouseholdPairingControls.AutomaticRole.ACCEPTOR -> {
                            Text(stringResource(R.string.erk_nsd_role_acceptor))
                            if(peerDiscovery!=null){
                                Button(enabled=!busy,onClick={
                                    if(Build.VERSION.SDK_INT>=37&&!peerDiscovery.hasLocalNetworkPermission())
                                        localPermissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
                                    else announceAndWait()
                                }){Text(stringResource(R.string.erk_nsd_announce_wait))}
                            }
                        }
                        null -> Unit
                    }
                    Text(stringResource(R.string.erk_pair_instructions))
                    OutlinedTextField(host,{if(it.length<=15)host=it},label={Text(stringResource(R.string.erk_pair_endpoint))},enabled=!busy,singleLine=true)
                    OutlinedTextField(port,{if(it.length<=5&&it.all(Char::isDigit))port=it},label={Text(stringResource(R.string.erk_pair_port))},enabled=!busy,singleLine=true)
                    Button(enabled=!busy&&host.isNotBlank()&&port.toIntOrNull()!=null,onClick={run{controls.acceptSync(host,port.toInt());Unit}}){Text(stringResource(R.string.erk_pair_sync_receive))}
                    Button(enabled=!busy&&host.isNotBlank()&&port.toIntOrNull()!=null,onClick={run{controls.sync(host,port.toInt());Unit}}){Text(stringResource(R.string.erk_pair_sync_now))}
                    Button(enabled=!busy&&host.isNotBlank()&&port.toIntOrNull()!=null,onClick={run{controls.receive(host,port.toInt())}}){Text(stringResource(R.string.erk_pair_receive))}
                    Button(enabled=!busy&&host.isNotBlank()&&port.toIntOrNull()!=null,onClick={run{controls.send(host,port.toInt());Unit}}){Text(stringResource(R.string.erk_pair_send))}
                    Button(enabled=!busy&&host.isNotBlank()&&port.toIntOrNull()!=null,onClick={run{delivered=controls.receivePending(host,port.toInt())}}){Text(stringResource(R.string.erk_pair_receive_batch))}
                    Button(enabled=!busy&&host.isNotBlank()&&port.toIntOrNull()!=null,onClick={run{delivered=controls.sendPending(host,port.toInt())}}){Text(stringResource(R.string.erk_pair_send_batch))}
                    delivered?.let{Text(stringResource(R.string.erk_pair_delivered,it))}
                    if(confirmRevoke){
                        Text(stringResource(R.string.erk_pair_revoke_notice))
                        Button(enabled=!busy,onClick={confirmRevoke=false;run{peerDiscovery?.setAutomaticEnabled(false);controls.revoke()}}){Text(stringResource(R.string.erk_pair_revoke_confirm))}
                    }else TextButton(enabled=!busy,onClick={confirmRevoke=true}){Text(stringResource(R.string.erk_pair_revoke))}
                }
                null -> if(!busy)Text(stringResource(R.string.erk_pair_unknown))
            }
        }},
        confirmButton={TextButton(enabled=!busy,onClick={closePanel()}){Text(stringResource(R.string.erk_pair_done))}},
        dismissButton={if(busy)TextButton(onClick={cancel()}){Text(stringResource(R.string.erk_pair_cancel))}})
}
@Composable private fun PairingQr(code:String){
    val matrix=remember(code){QRCodeWriter().encode(code,BarcodeFormat.QR_CODE,0,0,mapOf(EncodeHintType.MARGIN to 4))}
    Canvas(Modifier.size(224.dp).background(Color.White)){
        val unit=size.width/matrix.width
        for(y in 0 until matrix.height)for(x in 0 until matrix.width)if(matrix[x,y])
            drawRect(Color.Black,Offset(x*unit,y*unit),Size(unit,unit))
    }
}
