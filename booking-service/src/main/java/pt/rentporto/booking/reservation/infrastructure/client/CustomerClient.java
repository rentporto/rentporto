package pt.rentporto.booking.reservation.infrastructure.client;

import java.time.LocalDate;
import java.util.UUID;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Internal endpoint of the customer-service that computes the driver profile of a customer on a day.
 */
@FeignClient(name = "customer", url = "${rentporto.services.customer}",
        configuration = CustomerClientConfiguration.class)
interface CustomerClient {

    @GetMapping("/internal/customers/{id}/driver-profile")
    Profile driverProfile(
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
            @PathVariable UUID id,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate on);

    record Profile(UUID customerId, LocalDate on, int age, int licenseYears, boolean licenseValid) {
    }
}
