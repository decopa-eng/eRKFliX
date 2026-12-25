package dev.erkvision.fixture.continuity;

import android.app.Activity;
import android.os.Bundle;
import android.os.Process;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Log;
import android.widget.TextView;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

public final class ContinuityActivity extends Activity {
    private static final String TAG = "ContinuityFixture";
    private static final String ALIAS = "fixture-continuity-v1";
    private static final byte[] VALUE = "synthetic-profile-private-record-v1".getBytes(StandardCharsets.UTF_8);

    private static void require(boolean condition) {
        if (!condition) throw new IllegalStateException("Fixture invariant failed");
    }

    private String hash(byte[] data) throws Exception {
        byte[] bytes = MessageDigest.getInstance("SHA-256").digest(data);
        StringBuilder out = new StringBuilder();
        for (byte b : bytes) out.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
        return out.toString();
    }

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        TextView view = new TextView(this);
        setContentView(view);
        try {
            long version = getPackageManager().getPackageInfo(getPackageName(), 0).getLongVersionCode();
            String mode = getIntent().getStringExtra("mode");
            require("dev.erkvision.fixture.continuity".equals(getPackageName()));
            require(version == 100 || version == 200);
            File privateFile = new File(getFilesDir(), "fixture-profile.bin");
            File sealedFile = new File(getNoBackupFilesDir(), "fixture-sealed.bin");
            android.content.SharedPreferences prefs = getSharedPreferences("fixture-profile", MODE_PRIVATE);
            KeyStore store = KeyStore.getInstance("AndroidKeyStore");
            store.load(null);
            if ("seed".equals(mode)) {
                require(version == 100);
                require(!privateFile.exists() && !sealedFile.exists() && !store.containsAlias(ALIAS));
                require(!prefs.contains("profile"));
                require(prefs.edit().putString("profile", "SyntheticOne").putLong("position", 42125L).commit());
                Files.write(privateFile.toPath(), VALUE);
                KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
                generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                        .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
                SecretKey key = generator.generateKey();
                Cipher encrypt = Cipher.getInstance("AES/GCM/NoPadding");
                encrypt.init(Cipher.ENCRYPT_MODE, key);
                byte[] iv = encrypt.getIV();
                require(iv.length == 12);
                byte[] cipher = encrypt.doFinal(VALUE);
                byte[] sealed = Arrays.copyOf(iv, iv.length + cipher.length);
                System.arraycopy(cipher, 0, sealed, iv.length, cipher.length);
                Files.write(sealedFile.toPath(), sealed);
            } else {
                require("verify".equals(mode));
            }
            require("SyntheticOne".equals(prefs.getString("profile", null)));
            require(prefs.getLong("position", -1L) == 42125L);
            require(Arrays.equals(VALUE, Files.readAllBytes(privateFile.toPath())));
            require(store.containsAlias(ALIAS));
            byte[] sealed = Files.readAllBytes(sealedFile.toPath());
            require(sealed.length == 12 + VALUE.length + 16);
            Cipher decrypt = Cipher.getInstance("AES/GCM/NoPadding");
            decrypt.init(Cipher.DECRYPT_MODE, (SecretKey)store.getKey(ALIAS, null),
                    new GCMParameterSpec(128, Arrays.copyOf(sealed, 12)));
            require(Arrays.equals(VALUE, decrypt.doFinal(Arrays.copyOfRange(sealed, 12, sealed.length))));
            String marker = "PASS version=" + version + " uid=" + Process.myUid()
                    + " private=" + hash(VALUE) + " sealed=" + hash(sealed);
            view.setText(marker);
            Log.i(TAG, marker);
        } catch (Exception failure) {
            view.setText("FAIL fixture invariant");
            Log.e(TAG, "FAIL fixture invariant", failure);
        }
    }
}
