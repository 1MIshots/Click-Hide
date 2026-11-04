package app.aster.vpn;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import org.json.JSONObject;

final class UpdateManifest {
    static final String ALGORITHM = "SHA256withECDSA";
    static final String PLATFORM = "android-arm64";
    static final int MAX_ENVELOPE = 128 * 1024;
    private static final int MAX_PAYLOAD = 64 * 1024;
    private static final String PUBLIC_KEY =
            "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEysuGg8+Tfjx6VCi1lqFAh/S9+XbEmzsmzcBcDf4XicDh2XaORMTmbt32zmLHcTy2cM2JBja2onGHaRpd4o5acg==";
    static final PublicKey TRUSTED_KEY = trustedKey();

    private UpdateManifest() {}

    static final class Untrusted extends IOException {
        Untrusted() {
            super("Не удалось подтвердить подпись описания обновления.");
        }
    }

    static JSONObject verify(String text, PublicKey key) throws Exception {
        JSONObject envelope = JsonLimits.object(text, MAX_ENVELOPE);
        byte[] payload;
        try {
            payload = Base64.getDecoder().decode(envelope.getString("payload"));
            byte[] signature = Base64.getDecoder().decode(envelope.getString("signature"));
            if (payload.length == 0 || payload.length > MAX_PAYLOAD || signature.length > 80) {
                throw new Untrusted();
            }
            Signature verifier = Signature.getInstance(ALGORITHM);
            verifier.initVerify(key);
            verifier.update(payload);
            if (!verifier.verify(signature)) throw new Untrusted();
        } catch (GeneralSecurityException | IllegalArgumentException | org.json.JSONException failure) {
            throw new Untrusted();
        }
        JSONObject manifest = JsonLimits.object(new String(payload, StandardCharsets.UTF_8), MAX_PAYLOAD);
        if (manifest.optInt("schema") != 1 || !PLATFORM.equals(manifest.optString("platform"))) {
            throw new Untrusted();
        }
        return manifest;
    }

    private static PublicKey trustedKey() {
        try {
            byte[] der = Base64.getDecoder().decode(PUBLIC_KEY);
            return KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(der));
        } catch (GeneralSecurityException failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }
}
