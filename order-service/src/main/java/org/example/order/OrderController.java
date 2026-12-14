package org.example.order;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.Callable;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.*;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.*;
import reactor.core.scheduler.Schedulers;
@RestController @RequestMapping("/api/orders")
public class OrderController {
  private final OrderStore store;private final SupplierClient supplier;
  public OrderController(OrderStore store,SupplierClient supplier){this.store=store;this.supplier=supplier;}
  public record CreateOrder(@Positive long productId,@Positive int quantity,@NotBlank @Size(max=300) String address){}
  private static <T> Mono<T> blocking(Callable<T> f){return Mono.fromCallable(f).subscribeOn(Schedulers.boundedElastic());}
  @PostMapping @ResponseStatus(HttpStatus.CREATED)
  public Mono<Map<String,Object>> create(@Valid @RequestBody CreateOrder input,@RequestHeader("X-Request-ID") String rid){
    return blocking(()->{var result=supplier.check(input.productId(),input.quantity(),rid);if(!result.available())throw new ResponseStatusException(HttpStatus.CONFLICT,"Insufficient stock");return store.create(input.productId(),input.quantity(),input.address(),rid);});
  }
  @GetMapping public Mono<List<Map<String,Object>>> list(){return blocking(store::list);}
  @GetMapping("/{id}") public Mono<Map<String,Object>> get(@PathVariable UUID id){return blocking(()->store.get(id));}
  @PostMapping("/{id}/replay-event") @ResponseStatus(HttpStatus.ACCEPTED)
  public Mono<Map<String,Object>> replay(@PathVariable UUID id,@RequestHeader("X-Request-ID") String rid){return blocking(()->store.replay(id,rid));}
  @GetMapping(value="/{id}/events",produces=MediaType.TEXT_EVENT_STREAM_VALUE)
  public Flux<ServerSentEvent<OrderStore.Status>> events(@PathVariable UUID id){
    return blocking(()->store.get(id)).flatMapMany(ignored->Flux.defer(()->{
      AtomicInteger cursor=new AtomicInteger(-1);
      return Flux.interval(Duration.ZERO,Duration.ofSeconds(1)).onBackpressureDrop()
        .concatMap(t->blocking(()->store.changes(id,cursor.get())))
        .concatMapIterable(rows->rows)
        .doOnNext(s->cursor.set(s.version()))
        .map(s->ServerSentEvent.<OrderStore.Status>builder(s).id(Integer.toString(s.version())).event("status").build())
        .takeUntil(s->"DELIVERED".equals(s.data().status()));
    }));
  }
}