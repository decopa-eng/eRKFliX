package dev.jdtech.jellyfin.household

import dev.jdtech.jellyfin.core.presentation.household.HouseholdQrDecoder
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.*
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import dev.jdtech.jellyfin.core.R

/** Phone-only, explicitly opened camera. No network, recording or file output.
 * Camera lifecycle callbacks run on main; image decode on a dedicated thread. */
private class PairingCamera(private val context:Context,
    private val decoded:(String)->Unit,private val failed:()->Unit):AutoCloseable {
    private val main=Handler(Looper.getMainLooper())
    private val worker=HandlerThread("pairing-qr").apply{start()}
    private val handler=Handler(worker.looper)
    private var camera:CameraDevice?=null
    private var session:CameraCaptureSession?=null
    private var reader:ImageReader?=null
    private var preview:Surface?=null
    @Volatile private var closed=false
    private var started=false
    @Volatile private var delivered=false

    @SuppressLint("MissingPermission")
    fun start(texture:SurfaceTexture) {
        if(closed||started)return
        started=true
        try {
            check(ContextCompat.checkSelfPermission(context,Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)
            val manager=context.getSystemService(CameraManager::class.java)
            val id=manager.cameraIdList.firstOrNull{manager.getCameraCharacteristics(it)
                .get(CameraCharacteristics.LENS_FACING)==CameraCharacteristics.LENS_FACING_BACK}
                ?:error("No rear camera")
            val map=checkNotNull(manager.getCameraCharacteristics(id).get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP))
            val previewSizes=map.getOutputSizes(SurfaceTexture::class.java).toSet()
            val size=map.getOutputSizes(ImageFormat.YUV_420_888).filter{
                it in previewSizes && it.width in 320..1280 && it.height in 240..1280
            }.minByOrNull{kotlin.math.abs(it.width*it.height-640*480)}?:error("No bounded camera format")
            texture.setDefaultBufferSize(size.width,size.height)
            val surface=Surface(texture).also{preview=it}
            val images=ImageReader.newInstance(size.width,size.height,ImageFormat.YUV_420_888,2).also{reader=it}
            images.setOnImageAvailableListener({r->
                // Drop stale frames; no image or secret leaves the scanner.
                if(!closed&&!delivered){
                    try{
                        val result=r.acquireLatestImage()?.use{image->
                            val plane=image.planes.first()
                            val luma=HouseholdQrDecoder.luminance(plane.buffer,image.width,image.height,plane.rowStride,plane.pixelStride)
                            if(luma==null)null else try{HouseholdQrDecoder.decode(luma,image.width,image.height)}
                                finally{luma.fill(0)}
                        }
                        if(result!=null)main.post{
                            if(!closed&&!delivered){delivered=true;close();decoded(result)}
                        }
                    }catch(_:Exception){main.post{error()}}
                }else try{r.acquireLatestImage()?.close()}catch(_:Exception){}
            },handler)
            manager.openCamera(id,object:CameraDevice.StateCallback(){
                override fun onOpened(device:CameraDevice){
                    if(closed){device.close();return}
                    camera=device
                    try {
                        @Suppress("DEPRECATION")
                        device.createCaptureSession(listOf(surface,images.surface),object:CameraCaptureSession.StateCallback(){
                            override fun onConfigured(value:CameraCaptureSession){
                                if(closed){value.close();return}
                                session=value
                                try{
                                    val request=device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply{
                                        addTarget(surface);addTarget(images.surface)
                                        val af=manager.getCameraCharacteristics(id).get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)
                                        if(af?.contains(CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)==true)
                                            set(CaptureRequest.CONTROL_AF_MODE,CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                                    }.build()
                                    value.setRepeatingRequest(request,null,main)
                                }catch(_:Exception){error()}
                            }
                            override fun onConfigureFailed(value:CameraCaptureSession){value.close();error()}
                        },main)
                    }catch(_:Exception){error()}
                }
                override fun onDisconnected(device:CameraDevice){device.close();error()}
                override fun onError(device:CameraDevice,reason:Int){device.close();error()}
            },main)
        }catch(_:Exception){error()}
    }
    private fun error(){if(!closed){close();failed()}}
    override fun close(){
        if(closed)return
        closed=true
        runCatching{session?.close()};session=null
        runCatching{camera?.close()};camera=null
        runCatching{reader?.close()};reader=null
        runCatching{preview?.release()};preview=null
        worker.quitSafely()
    }
}

@Composable private fun HouseholdQrScan(onCode:(String)->Unit,onCancel:()->Unit) {
    val context=LocalContext.current
    val currentCode by rememberUpdatedState(onCode)
    var failed by remember{mutableStateOf(false)}
    val scanner=remember{PairingCamera(context,{currentCode(it)},{failed=true})}
    DisposableEffect(scanner){onDispose{scanner.close()}}
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text(stringResource(R.string.erk_pair_scan_instruction))
        if(failed) Text(stringResource(R.string.erk_pair_scan_failed),color=MaterialTheme.colorScheme.error)
        else AndroidView(
            factory={ctx->TextureView(ctx).apply{
                surfaceTextureListener=object:TextureView.SurfaceTextureListener{
                    override fun onSurfaceTextureAvailable(surface:SurfaceTexture,width:Int,height:Int){scanner.start(surface)}
                    override fun onSurfaceTextureSizeChanged(surface:SurfaceTexture,width:Int,height:Int){}
                    override fun onSurfaceTextureDestroyed(surface:SurfaceTexture):Boolean{scanner.close();return true}
                    override fun onSurfaceTextureUpdated(surface:SurfaceTexture){}
                }
            }},
            modifier=Modifier.fillMaxWidth().height(220.dp))
        TextButton(onClick=onCancel){Text(stringResource(R.string.erk_pair_scan_cancel))}
    }
}

@Composable private fun HouseholdQrScanButton(enabled:Boolean,onStart:()->Unit) {
    val context=LocalContext.current
    var denied by remember{mutableStateOf(false)}
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){
        if(it){denied=false;onStart()}else denied=true
    }
    val available=context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA) &&
        !context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    if(available){
        TextButton(enabled=enabled,onClick={
            if(ContextCompat.checkSelfPermission(context,Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)onStart()
            else permission.launch(Manifest.permission.CAMERA)
        }){Text(stringResource(R.string.erk_pair_scan))}
        if(denied) Text(stringResource(R.string.erk_pair_scan_denied))
    }
}


/** The app owns Android permission/camera APIs (R28). No TV camera path.
 * Decode fills the common dialog's password field; explicit pair still required. */
@Composable
internal fun HouseholdQrScanEntry(enabled:Boolean,onCode:(String)->Unit) {
    var scanning by remember {mutableStateOf(false)}
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle){
        val observer=LifecycleEventObserver{_,event->
            if(event==Lifecycle.Event.ON_PAUSE||event==Lifecycle.Event.ON_STOP)scanning=false
        }
        lifecycle.addObserver(observer)
        onDispose{lifecycle.removeObserver(observer)}
    }
    LaunchedEffect(enabled){if(!enabled)scanning=false}
    if(scanning&&enabled) HouseholdQrScan(
        onCode={code->scanning=false;onCode(code)},
        onCancel={scanning=false})
    else HouseholdQrScanButton(enabled){scanning=true}
}


@Composable
internal fun HouseholdQrScanEntry(enabled:Boolean,onCode:(String)->Unit) {
    var scanning by remember {mutableStateOf(false)}
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle){
        val observer=LifecycleEventObserver{_,event->
            if(event==Lifecycle.Event.ON_PAUSE||event==Lifecycle.Event.ON_STOP)scanning=false
        }
        lifecycle.addObserver(observer)
        onDispose{lifecycle.removeObserver(observer)}
    }
    LaunchedEffect(enabled){if(!enabled)scanning=false}
    if(scanning&&enabled) HouseholdQrScan(onCode={code->scanning=false;onCode(code)},onCancel={scanning=false})
    else HouseholdQrScanButton(enabled){scanning=true}
}
