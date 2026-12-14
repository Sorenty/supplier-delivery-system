package org.example.delivery;
import java.util.UUID;
public final class Events {
  private Events(){}
  public record OrderCreated(UUID eventId,UUID orderId,String address,String requestId){}
  public record DeliveryStatusChanged(UUID eventId,UUID orderId,String status,int version,String requestId){}
}