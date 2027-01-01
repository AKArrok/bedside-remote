package local.bedside.remote;

import android.security.keystore.*;
import android.util.Base64;
import java.security.*;
import java.security.spec.ECGenParameterSpec;
import org.json.JSONObject;

// Only the public key leaves Android. Use a separate key for each transport and host.
final class DeviceKey {
    private final KeyStore store;
    private final String alias;
    DeviceKey(String host) throws Exception {
        alias="bedside.v1."+host;
        store=KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
    }
    void forget() throws Exception {store.deleteEntry(alias);}
    String enroll() throws Exception {
        if(!store.containsAlias(alias)){
            KeyPairGenerator g=KeyPairGenerator.getInstance("EC","AndroidKeyStore");
            g.initialize(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(new ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256).build());
            g.generateKeyPair();
        }
        return Base64.encodeToString(store.getCertificate(alias).getPublicKey().getEncoded(),Base64.NO_WRAP);
    }
    String resume(Bridge client) throws Exception {
        if(!store.containsAlias(alias))throw new Bridge.Failure(401);
        byte[] der=store.getCertificate(alias).getPublicKey().getEncoded();
        StringBuilder hex=new StringBuilder();
        for(byte b:MessageDigest.getInstance("SHA-256").digest(der))hex.append(String.format("%02x",b&255));
        String id=hex.toString();
        String nonce=new JSONObject(client.auth(id,null)).getString("nonce");
        if(!nonce.matches("[A-Za-z0-9_-]{43}"))throw new Bridge.Failure(401);
        Signature signer=Signature.getInstance("SHA256withECDSA");
        signer.initSign((PrivateKey)store.getKey(alias,null));
        signer.update(("Bedside/v1/"+nonce).getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        return new JSONObject(client.auth(id,Base64.encodeToString(signer.sign(),Base64.NO_WRAP))).getString("token");
    }
}
