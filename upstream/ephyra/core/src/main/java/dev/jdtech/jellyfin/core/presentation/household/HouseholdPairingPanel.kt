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
import dev.jdtech.jellyfin.application.profiles.port.HouseholdPairingControls
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdProfiles
import dev.jdtech.jellyfin.domain.profiles.model.HouseholdViewingState
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.*

/** Experimental explicit foreground pairing, not automatic background sync. */
@Composable
internal fun HouseholdPairingPanel(controls:HouseholdPairingControls,snapshot:HouseholdProfiles,
    parentBusy:Boolean,onRefresh:()->Unit) {
    var open by remember {mutableStateOf(false)}
    var status by remember {mutableStateOf<HouseholdPairingControls.Status?>(null)}
    var busy by remember {mutableStateOf(false)}
    var failed by remember {mutableStateOf(false)}
    var confirmRevoke by remember {mutableStateOf(false)}
    var host by remember {mutableStateOf("")}
    var port by remember {mutableStateOf("48721")}
    var invitation by remember {mutableStateOf("")}
    var offer by remember {mutableStateOf<HouseholdPairingControls.Offer?>(null)}
    var displayCode by remember {mutableStateOf("")}
    var job by remember {mutableStateOf<Job?>(null)}
    var selected by remember(snapshot.activeId){mutableStateOf<HouseholdViewingState?>(null)}
    val scope=rememberCoroutineScope()
    val profile=snapshot.profiles.firstOrNull{it.id==snapshot.activeId&&it.pin==null}
    val records=snapshot.viewing.filter{it.profileId==profile?.id&&it.media.provider=="local-document"}
    fun cancel(){offer?.close();offer=null;job?.cancel();job=null;displayCode="";invitation=""}
    DisposableEffect(controls){onDispose{cancel()}}
    fun run(action:suspend()->Unit){
        if(busy)return
        busy=true;failed=false
        job=scope.launch {
            try{action();status=controls.status();onRefresh()}
            catch(e:CancellationException){throw e}
            catch(_:Exception){failed=true;status=runCatching{controls.status()}.getOrNull()}
            finally{offer?.close();offer=null;displayCode="";invitation="";busy=false}
        }
    }
    TextButton(enabled=!parentBusy,onClick={open=true;run{status=controls.status()}}){Text("Cihaz eşitlemesi (deneysel)")}
    if(!open)return
    AlertDialog(onDismissRequest={if(!busy){open=false;cancel()}},
        title={Text("Cihaz eşitlemesi (deneysel)")},
        text={Column(Modifier.heightIn(max=480.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)){
            Text("Yalnızca güvendiğiniz cihazla, yerel ağda ve açık onayla. İlk eşleştirme tek medya kaydı içindir. İki cihazda aynı içeriği seçin.")
            if(failed)Text("İşlem tamamlanamadı. Yerel kayıt korunur; iki cihazın durumunu kontrol edin.",color=MaterialTheme.colorScheme.error)
            if(busy)CircularProgressIndicator()
            when(status?.state){
                HouseholdPairingControls.State.LOCAL_ONLY -> {
                    Text("Eşleştirme yok")
                    if(profile==null)Text("PIN koruması olmayan etkin profil gerekli.")
                    for(record in records.take(100)){
                        TextButton(enabled=!busy,onClick={selected=record}){
                            Text((if(selected==record)"✓ " else "")+(record.displayTitle?:record.media.item.take(12)))
                        }
                    }
                    if(records.isEmpty())Text("Önce yerel bir video oynatın.")
                    OutlinedTextField(host,{if(it.length<=15)host=it},label={Text("Bu cihazın yerel IPv4 adresi")},enabled=!busy,singleLine=true)
                    OutlinedTextField(port,{if(it.length<=5&&it.all(Char::isDigit))port=it},label={Text("Bağlantı noktası")},enabled=!busy,singleLine=true)
                    Button(enabled=!busy&&selected!=null&&host.isNotBlank()&&port.toIntOrNull()!=null,onClick={
                        val record=selected?:return@Button
                        run {
                            val session=controls.offer(record.profileId,record.media,host,port.toInt())
                            offer=session;displayCode=session.code;session.awaitConfirmed()
                        }
                    }){Text("İki dakikalık davet oluştur")}
                    if(displayCode.isNotEmpty()){
                        Text("Gizli davet. Yalnızca fiziksel olarak güvendiğiniz cihazla paylaşın; ekran görüntüsü veya bulut kaydı almayın.")
                        PairingQr(displayCode)
                        Text(displayCode,style=MaterialTheme.typography.bodySmall)
                    }
                    OutlinedTextField(invitation,{if(it.length<=170)invitation=it},label={Text("Gizli davet kodu")},visualTransformation=PasswordVisualTransformation(),enabled=!busy)
                    Button(enabled=!busy&&selected!=null&&invitation.length==170,onClick={
                        val record=selected?:return@Button
                        val code=invitation
                        run{controls.join(record.profileId,record.media,code)}
                    }){Text("Davetle eşleş")}
                }
                HouseholdPairingControls.State.ACTIVE -> {
                    Text("Yerel eşleştirme etkin · bekleyen: ${status?.pending ?: 0}")
                    Text("Karşı cihazın da eşleştirmeyi tamamladığını doğrulayın. Alıcıda önce dinlemeyi başlatın, göndericide tek güncelleme gönderin.")
                    OutlinedTextField(host,{if(it.length<=15)host=it},label={Text("Alıcı IPv4 / dinleme için kendi IPv4 adresiniz")},enabled=!busy,singleLine=true)
                    OutlinedTextField(port,{if(it.length<=5&&it.all(Char::isDigit))port=it},label={Text("Bağlantı noktası")},enabled=!busy,singleLine=true)
                    Button(enabled=!busy&&host.isNotBlank()&&port.toIntOrNull()!=null,onClick={run{controls.receive(host,port.toInt())}}){Text("30 saniye dinle")}
                    Button(enabled=!busy&&host.isNotBlank()&&port.toIntOrNull()!=null,onClick={run{controls.send(host,port.toInt());Unit}}){Text("Bir güncelleme gönder")}
                    if(confirmRevoke){
                        Text("Ağ eşleştirmesi iptal edilir; yerel kayıt korunur. Yeniden eşleştirme bu adayda yok.")
                        Button(enabled=!busy,onClick={confirmRevoke=false;run{controls.revoke()}}){Text("İptali onayla")}
                    }else TextButton(enabled=!busy,onClick={confirmRevoke=true}){Text("Eşleştirmeyi iptal et")}
                }
                HouseholdPairingControls.State.REVOKED -> Text("Ağ eşleştirmesi iptal edildi. Yerel profil kullanılabilir.")
                null -> if(!busy)Text("Durum okunamadı.")
            }
        }},
        confirmButton={TextButton(enabled=!busy,onClick={open=false;cancel()}){Text("Tamam")}},
        dismissButton={if(busy)TextButton(onClick={cancel()}){Text("İşlemi iptal et")}})
}
@Composable private fun PairingQr(code:String){
    val matrix=remember(code){QRCodeWriter().encode(code,BarcodeFormat.QR_CODE,0,0,mapOf(EncodeHintType.MARGIN to 4))}
    Canvas(Modifier.size(224.dp).background(Color.White)){
        val unit=size.width/matrix.width
        for(y in 0 until matrix.height)for(x in 0 until matrix.width)if(matrix[x,y])
            drawRect(Color.Black,Offset(x*unit,y*unit),Size(unit,unit))
    }
}
