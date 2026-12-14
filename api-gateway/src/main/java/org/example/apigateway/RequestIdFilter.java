package org.example.apigateway;
import java.util.UUID;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.server.*;
import reactor.core.publisher.Mono;
@Component @Order(-100)
public class RequestIdFilter implements WebFilter {
  private static final org.slf4j.Logger log=LoggerFactory.getLogger(RequestIdFilter.class);
  public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
    String id=exchange.getRequest().getHeaders().getFirst("X-Request-ID");
    if(id==null || !id.matches("[A-Za-z0-9._-]{1,100}")) id=UUID.randomUUID().toString();
    final String rid=id;
    var request=exchange.getRequest().mutate().headers(h->h.set("X-Request-ID",rid)).build();
    exchange.getResponse().beforeCommit(()->{exchange.getResponse().getHeaders().set("X-Request-ID",rid);return Mono.empty();});
    log.info("requestId={} HTTP {} {}",rid,request.getMethod(),request.getURI().getPath());
    return chain.filter(exchange.mutate().request(request).build());
  }
}