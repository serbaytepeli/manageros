package com.manageros.core.ai;

import com.manageros.core.common.crypto.Hashing;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * HMAC-SHA256 request signing for core → AI service calls. The signature covers a timestamp, the HTTP
 * method, the path and a hash of the body, so captured requests cannot be replayed outside a short window
 * or altered in transit.
 */
public final class InternalRequestSigner {

    public static final String TIMESTAMP_HEADER = "X-ManagerOS-Timestamp";
    public static final String SIGNATURE_HEADER = "X-ManagerOS-Signature";
    public static final String SUBSCRIPTION_TOKEN_HEADER = "X-ManagerOS-Subscription-Token";
    public static final String SUBSCRIPTION_MODEL_HEADER = "X-ManagerOS-Subscription-Model";

    private InternalRequestSigner() {
    }

    public static String sign(String secret, long epochSeconds, String method, String path, byte[] body) {
        return sign(secret, epochSeconds, method, path, body, null, null);
    }

    /**
     * Also covers the manager's ChatGPT plan token and model when present, so neither can be swapped between
     * requests (or users) in transit.
     */
    public static String sign(String secret, long epochSeconds, String method, String path, byte[] body,
                              String subscriptionToken, String subscriptionModel) {
        String canonical = epochSeconds + "\n" + method.toUpperCase() + "\n" + path + "\n" + Hashing.sha256Hex(body);
        if (subscriptionToken != null) {
            canonical += "\nsub:" + Hashing.sha256Hex(subscriptionToken.getBytes(StandardCharsets.UTF_8)) + "\n"
                    + (subscriptionModel == null ? "" : subscriptionModel);
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
