package app.aster.vpn;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;
import org.json.JSONObject;

final class UpdateManifestFixture {
    private final KeyPair keys;

    UpdateManifestFixture() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        keys = generator.generateKeyPair();
    }

    PublicKey key() { return keys.getPublic(); }

    String sign(JSONObject release) throws Exception {
        byte[] payload = new JSONObject(release.toString())
                .put("schema", 1).put("platform", "android-arm64")
                .toString().getBytes(StandardCharsets.UTF_8);
        Signature signer = Signature.getInstance("SHA256withECDSA");
        signer.initSign(keys.getPrivate());
        signer.update(payload);
        return new JSONObject(release.toString())
                .put("payload", Base64.getEncoder().encodeToString(payload))
                .put("signature", Base64.getEncoder().encodeToString(signer.sign()))
                .toString();
    }
}
