package com.studenthub.student_info_service.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** Reads each service's /api/exceptions/... report for the management "Exceptions" page. Never throws: a failure becomes an error message. */
@Component
public class ServiceExceptionsClient {

    /** One item as the other services send it (see ExceptionItem in payment / transport / notification). */
    public record RemoteItem(String code, String severity, String title, String detail, Long studentId,
                             String entityType, Long entityId, Double amount, Long ageDays, LocalDate since) {}

    public record RemoteReport(String source, LocalDateTime asOf, List<RemoteItem> items, Map<String, Object> facts) {}

    /** report is null when the service could not be read; error then says why */
    public record Result(RemoteReport report, String error) {
        public boolean ok() { return report != null; }
    }

    private final RestClient http;
    private final Map<String, String> urls;

    public ServiceExceptionsClient(@Value("${payment.service.url:http://localhost:8092}") String paymentUrl,
                                   @Value("${transport.service.url:http://localhost:8093}") String transportUrl,
                                   @Value("${notification.service.url:http://localhost:8094}") String notificationUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(10000);
        this.http = RestClient.builder().requestFactory(factory).build();
        this.urls = Map.of("payment", paymentUrl + "/api/exceptions/fee",
                "transport", transportUrl + "/api/exceptions/transport",
                "notification", notificationUrl + "/api/exceptions/communication");
    }

    /** @param source payment, transport or notification */
    public Result fetch(String source, LocalDateTime asOf) {
        String url = urls.get(source) + (asOf != null ? "?asOf=" + asOf : "");
        try {
            RemoteReport r = http.get().uri(url).retrieve().body(new ParameterizedTypeReference<RemoteReport>() {});
            return r == null ? new Result(null, "empty response") : new Result(r, null);
        } catch (RestClientException e) {
            return new Result(null, e.getMessage() != null && e.getMessage().contains("Connection refused")
                    ? "service not reachable" : "could not read the report");
        }
    }
}
