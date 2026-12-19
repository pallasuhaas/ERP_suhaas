package com.studenthub.student_info_service.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

/** Reads the fee and transport analytics of the other services, for the downloadable reports. */
@Component
public class AnalyticsClient {

    private final RestClient http;
    private final String paymentUrl;
    private final String transportUrl;
    private final ObjectMapper mapper = new ObjectMapper();

    public AnalyticsClient(@Value("${payment.service.url:http://localhost:8092}") String paymentUrl,
                           @Value("${transport.service.url:http://localhost:8093}") String transportUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(15000);
        this.http = RestClient.builder().requestFactory(factory).build();
        this.paymentUrl = paymentUrl;
        this.transportUrl = transportUrl;
    }

    public JsonNode fee(String academicYear) {
        return get(paymentUrl + "/api/analytics/fee?academicYear=" + academicYear, "Fee", "payment-service");
    }

    public JsonNode transport(String academicYear) {
        return get(transportUrl + "/api/analytics/transport?academicYear=" + academicYear, "Transport", "transport-service");
    }

    /** 503 with a readable message when the service is down; its own 4xx message is passed on */
    private JsonNode get(String url, String what, String service) {
        try {
            JsonNode n = http.get().uri(url).retrieve().body(JsonNode.class);
            if (n == null) throw new RestClientException("empty response");
            return n;
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().is4xxClientError()) {
                String msg = what + " figures couldn't be read.";
                try { msg = mapper.readTree(e.getResponseBodyAsString()).path("message").asText(msg); } catch (Exception ignored) { }
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, msg);
            }
            throw down(what, service);
        } catch (RestClientException e) {
            throw down(what, service);
        }
    }

    private static ResponseStatusException down(String what, String service) {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                what + " figures aren't available right now (" + service + " is not responding). Please try again shortly.");
    }
}
