package rw.misic.parkingmanager.integrations.service.executor;

import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/**
 * Builds one-off {@link RestClient} instances with per-call timeouts. Cheap enough to create
 * per call — the underlying request factory holds no connection state. If we need pooling
 * / HTTP/2, swap in Apache HttpClient-backed factory here.
 */
@Component
public class HttpClientFactory {

    public RestClient build(long timeoutMs) {
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        Duration d = Duration.ofMillis(Math.max(1_000L, timeoutMs));
        rf.setConnectTimeout(d);
        rf.setReadTimeout(d);
        return RestClient.builder().requestFactory(rf).build();
    }
}
