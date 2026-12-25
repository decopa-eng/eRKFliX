package dev.decopa.erkvision.fixture;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.DocumentsContract;

/** Fixed test recipient, fixed document, shell DUMP-protected manifest receiver. */
public final class GrantControlReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context,Intent intent){
        Uri uri=DocumentsContract.buildDocumentUri(FixtureDocumentsProvider.AUTHORITY,FixtureDocumentsProvider.DOC);
        Uri slow=DocumentsContract.buildDocumentUri(FixtureDocumentsProvider.AUTHORITY,FixtureDocumentsProvider.SLOW);
        String recipient="dev.jdtech.jellyfin.player.local.test";
        int mode=Intent.FLAG_GRANT_READ_URI_PERMISSION;
        if("dev.decopa.erkvision.fixture.GRANT".equals(intent.getAction())){
            try {
                // Fail explicitly if the exact installed recipient is not visible.
                context.getPackageManager().getPackageInfo(recipient,0);
            }catch(android.content.pm.PackageManager.NameNotFoundException e){setResultCode(2);return;}
            context.grantUriPermission(recipient,uri,mode);
            context.grantUriPermission(recipient,slow,mode);
        }else if("dev.decopa.erkvision.fixture.REVOKE".equals(intent.getAction())){
            context.revokeUriPermission(recipient,uri,mode);
            context.revokeUriPermission(recipient,slow,mode);
        }else{setResultCode(0);return;}
        setResultCode(1);
    }
}
