package com.manageros.ai.security;

import com.manageros.ai.config.AiServiceProperties;
import com.manageros.ai.error.Problems;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Rejects every {@code /internal/**} request that is not signed by the core service with the shared internal
 * secret. Signatures older or newer than the configured skew are rejected to limit replay.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class SignatureVerificationFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(SignatureVerificationFilter.class);

    private final AiServiceProperties properties;
    private final Clock clock;

    public SignatureVerificationFilter(AiServiceProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/internal/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long declared = request.getContentLengthLong();
        if (declared > properties.maxBodyBytes()) {
            Problems.write(response, HttpStatus.CONTENT_TOO_LARGE, "payload-too-large", "Request body is too large");
            return;
        }
        byte[] body = readBounded(request.getInputStream(), properties.maxBodyBytes());
        if (body == null) {
            Problems.write(response, HttpStatus.CONTENT_TOO_LARGE, "payload-too-large", "Request body is too large");
            return;
        }
        String tsHeader = request.getHeader(RequestSignatureVerifier.TIMESTAMP_HEADER);
        String signature = request.getHeader(RequestSignatureVerifier.SIGNATURE_HEADER);
        long ts;
        try {
            ts = Long.parseLong(tsHeader);
        } catch (NumberFormatException e) {
            reject(response, request, "missing or malformed timestamp");
            return;
        }
        long now = clock.instant().getEpochSecond();
        if (Math.abs(now - ts) > properties.signatureMaxSkew().toSeconds()) {
            reject(response, request, "timestamp outside allowed window");
            return;
        }
        String subscriptionToken = request.getHeader(RequestSignatureVerifier.SUBSCRIPTION_TOKEN_HEADER);
        String subscriptionModel = request.getHeader(RequestSignatureVerifier.SUBSCRIPTION_MODEL_HEADER);
        if (!RequestSignatureVerifier.verify(properties.internalSecret(), ts, request.getMethod(), request.getRequestURI(),
                body, subscriptionToken, subscriptionModel, signature)) {
            reject(response, request, "signature mismatch");
            return;
        }
        if (subscriptionToken != null && !subscriptionToken.isBlank()) {
            // Held only for this request; never logged or stored (see SubscriptionCredential).
            request.setAttribute(com.manageros.ai.llm.SubscriptionCredential.REQUEST_ATTRIBUTE,
                    new com.manageros.ai.llm.SubscriptionCredential(subscriptionToken, subscriptionModel));
        }
        chain.doFilter(new CachedBodyRequest(request, body), response);
    }

    private static void reject(HttpServletResponse response, HttpServletRequest request, String reason) throws IOException {
        log.warn("Rejected unsigned internal request: method={} path={} reason={}", request.getMethod(),
                request.getRequestURI(), reason);
        Problems.write(response, HttpStatus.UNAUTHORIZED, "invalid-signature", "Request signature is invalid");
    }

    private static byte[] readBounded(InputStream in, long max) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        long total = 0;
        int n;
        while ((n = in.read(buffer)) != -1) {
            total += n;
            if (total > max) {
                return null;
            }
            out.write(buffer, 0, n);
        }
        return out.toByteArray();
    }

    static final class CachedBodyRequest extends HttpServletRequestWrapper {
        private final byte[] body;

        CachedBodyRequest(HttpServletRequest request, byte[] body) {
            super(request);
            this.body = body;
        }

        @Override
        public ServletInputStream getInputStream() {
            ByteArrayInputStream in = new ByteArrayInputStream(body);
            return new ServletInputStream() {
                @Override
                public boolean isFinished() {
                    return in.available() == 0;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener listener) {
                    throw new UnsupportedOperationException();
                }

                @Override
                public int read() {
                    return in.read();
                }

                @Override
                public int read(byte[] b, int off, int len) {
                    return in.read(b, off, len);
                }
            };
        }

        @Override
        public BufferedReader getReader() {
            return new BufferedReader(new InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
        }

        @Override
        public int getContentLength() {
            return body.length;
        }

        @Override
        public long getContentLengthLong() {
            return body.length;
        }
    }
}
