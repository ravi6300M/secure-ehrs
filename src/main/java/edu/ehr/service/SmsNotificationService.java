package edu.ehr.service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class SmsNotificationService {
    private static final Logger log = LoggerFactory.getLogger(SmsNotificationService.class);
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final String accountSid;
    private final String authToken;
    private final String fromNumber;

    public SmsNotificationService(@Value("${ehr.sms.twilio-account-sid:}") String accountSid,
                                  @Value("${ehr.sms.twilio-auth-token:}") String authToken,
                                  @Value("${ehr.sms.twilio-from-number:}") String fromNumber) {
        this.accountSid = accountSid;
        this.authToken = authToken;
        this.fromNumber = fromNumber;
    }

    public DeliveryStatus sendOpRegistration(String mobileNumber, String registrationNumber) {
        if (accountSid.isBlank() || authToken.isBlank() || fromNumber.isBlank()) {
            return DeliveryStatus.NOT_CONFIGURED;
        }
        try {
            String endpoint = "https://api.twilio.com/2010-04-01/Accounts/" + accountSid + "/Messages.json";
            String form = "To=" + encode(mobileNumber)
                    + "&From=" + encode(fromNumber)
                    + "&Body=" + encode("Your OP registration number is " + registrationNumber + ". Keep it for your clinic visit.");
            String credentials = Base64.getEncoder().encodeToString(
                    (accountSid + ":" + authToken).getBytes(StandardCharsets.UTF_8));
            HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(10))
                    .header("Authorization", "Basic " + credentials)
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(form))
                    .build();
            HttpResponse<Void> response = client.send(request, HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() >= 200 && response.statusCode() < 300) return DeliveryStatus.SENT;
            log.warn("OP registration SMS provider returned HTTP {}", response.statusCode());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            log.warn("OP registration SMS delivery was interrupted");
        } catch (Exception exception) {
            log.warn("OP registration SMS delivery failed: {}", exception.getClass().getSimpleName());
        }
        return DeliveryStatus.FAILED;
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    public enum DeliveryStatus { SENT, NOT_CONFIGURED, FAILED }
}
