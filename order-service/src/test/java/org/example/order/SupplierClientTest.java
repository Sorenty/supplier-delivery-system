package org.example.order;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.*;
import org.springframework.http.HttpStatus;
import static org.junit.jupiter.api.Assertions.*;
class SupplierClientTest {
 @Test void retriesNetworkAndServerErrors(){assertTrue(SupplierClient.temporary(new ResourceAccessException("timeout")));assertTrue(SupplierClient.temporary(new HttpServerErrorException(HttpStatus.SERVICE_UNAVAILABLE)));}
 @Test void doesNotRetryBusinessErrors(){assertFalse(SupplierClient.temporary(new HttpClientErrorException(HttpStatus.NOT_FOUND)));}
}