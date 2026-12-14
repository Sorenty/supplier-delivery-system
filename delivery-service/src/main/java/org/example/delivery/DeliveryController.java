package org.example.delivery;
import java.util.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api/deliveries")
public class DeliveryController {
  private final DeliveryStore store;
  public DeliveryController(DeliveryStore store){this.store=store;}
  public record ChangeStatus(@NotBlank String status){}
  @GetMapping public List<Map<String,Object>> list(){return store.list();}
  @GetMapping("/by-order/{id}") public Map<String,Object> byOrder(@PathVariable UUID id){return store.byOrder(id);}
  @PatchMapping("/{id}/status") public Map<String,Object> change(@PathVariable UUID id,@Valid @RequestBody ChangeStatus input,@RequestHeader("X-Request-ID") String rid){return store.change(id,input.status(),rid);}
}