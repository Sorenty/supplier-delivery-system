package org.example.order;
import java.time.Duration;
import java.util.function.Supplier;
import org.slf4j.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;
import org.springframework.web.server.ResponseStatusException;
import io.github.resilience4j.retry.*;
import io.github.resilience4j.circuitbreaker.*;
@Component
public class SupplierClient {
  private static final Logger log=LoggerFactory.getLogger(SupplierClient.class);
  private final RestClient client;
  private final Retry retry=Retry.of("supplier",RetryConfig.custom().maxAttempts(3).waitDuration(Duration.ofMillis(250)).retryOnException(SupplierClient::temporary).build());
  private final CircuitBreaker breaker=CircuitBreaker.of("supplier",CircuitBreakerConfig.custom().slidingWindowSize(4).minimumNumberOfCalls(2).failureRateThreshold(50).waitDurationInOpenState(Duration.ofSeconds(8)).permittedNumberOfCallsInHalfOpenState(1).automaticTransitionFromOpenToHalfOpenEnabled(true).recordException(SupplierClient::temporary).ignoreException(e->!temporary(e)).build());
  public SupplierClient(@Value("${supplier.url}") String url){
    var factory=new SimpleClientHttpRequestFactory();factory.setConnectTimeout(1000);factory.setReadTimeout(1500);
    client=RestClient.builder().baseUrl(url).requestFactory(factory).build();
    breaker.getEventPublisher().onStateTransition(e->log.warn("CIRCUIT {}",e.getStateTransition()));
  }
  static boolean temporary(Throwable e){return e instanceof ResourceAccessException || (e instanceof RestClientResponseException x && x.getStatusCode().is5xxServerError());}
  public record Availability(long productId,boolean available,int stock){}
  public Availability check(long productId,int quantity,String requestId){
    Supplier<Availability> call=()->{
      log.info("requestId={} HTTP Supplier availability productId={}",requestId,productId);
      return client.get().uri("/api/suppliers/products/{id}/availability?quantity={q}",productId,quantity).header("X-Request-ID",requestId).retrieve().body(Availability.class);
    };
    try{
      var result=breaker.executeSupplier(Retry.decorateSupplier(retry,call));
      if(result==null) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Empty supplier response");
      return result;
    }catch(HttpClientErrorException.NotFound e){throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Product not found");}
    catch(CallNotPermittedException|ResourceAccessException|HttpServerErrorException e){
      log.warn("requestId={} SUPPLIER_UNAVAILABLE circuit={} cause={}",requestId,breaker.getState(),e.getClass().getSimpleName());
      throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Supplier temporarily unavailable; retry later");
    }catch(RestClientException e){throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"Unexpected supplier response");}
  }
}