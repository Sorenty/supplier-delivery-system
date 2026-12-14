package org.example.order;
import java.util.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.*;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
@Service
public class OrderStore {
  private static final Logger log=LoggerFactory.getLogger(OrderStore.class);
  private final JdbcTemplate db; private final Outbox outbox; private final ObjectMapper json;
  public OrderStore(JdbcTemplate db,Outbox outbox,ObjectMapper json){this.db=db;this.outbox=outbox;this.json=json;}
  @Transactional
  public Map<String,Object> create(long productId,int quantity,String address,String rid){
    UUID id=UUID.randomUUID();
    db.update("INSERT INTO orders(id,product_id,quantity,address,status,version) VALUES(?,?,?,?,'CREATED',0)",id,productId,quantity,address);
    history(id,0,"CREATED",rid);
    UUID eventId=UUID.randomUUID();outbox.add(eventId,BrokerConfig.ORDERS,new Events.OrderCreated(eventId,id,address,rid),rid);
    log.info("requestId={} CREATED orderId={} eventId={}",rid,id,eventId);
    return get(id);
  }
  public Map<String,Object> get(UUID id){var rows=db.queryForList("SELECT * FROM orders WHERE id=?",id);if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Order not found");return rows.getFirst();}
  public List<Map<String,Object>> list(){return db.queryForList("SELECT * FROM orders ORDER BY created_at DESC");}
  public record Status(int version,String status,String requestId){}
  public List<Status> changes(UUID id,int after){return db.query("SELECT version,status,request_id FROM order_history WHERE order_id=? AND version>? ORDER BY version",(rs,n)->new Status(rs.getInt(1),rs.getString(2),rs.getString(3)),id,after);}
  private void history(UUID id,int version,String status,String rid){db.update("INSERT INTO order_history(order_id,version,status,request_id) VALUES(?,?,?,?)",id,version,status,rid);}
  @Transactional @RabbitListener(queues=BrokerConfig.STATUS)
  public void receive(String payload) throws Exception {
    var e=json.readValue(payload,Events.DeliveryStatusChanged.class);
    if(e.version()<1 || e.version()>3 || !List.of("DELIVERY_CREATED","IN_TRANSIT","DELIVERED").get(e.version()-1).equals(e.status())) throw new IllegalArgumentException("Invalid event status");
    int current=((Number)db.queryForMap("SELECT version FROM orders WHERE id=? FOR UPDATE",e.orderId()).get("version")).intValue();
    if(e.version()<=current){log.info("requestId={} DUPLICATE status eventId={}",e.requestId(),e.eventId());return;}
    if(e.version()!=current+1)throw new IllegalStateException("Out of order event");
    db.update("UPDATE orders SET status=?,version=? WHERE id=?",e.status(),e.version(),e.orderId());
    history(e.orderId(),e.version(),e.status(),e.requestId());
    log.info("requestId={} CONSUMED queue={} eventId={} orderId={} status={}",e.requestId(),BrokerConfig.STATUS,e.eventId(),e.orderId(),e.status());
  }
  @Transactional public Map<String,Object> replay(UUID id,String rid){
    get(id);
    var event=db.queryForMap("SELECT queue,payload,request_id FROM outbox WHERE queue=? AND payload::jsonb->>'orderId'=? ORDER BY seq LIMIT 1",BrokerConfig.ORDERS,id.toString());
    // Test hook: enqueue the exact same event again, with its original eventId.
    db.update("UPDATE outbox SET published=false WHERE queue=? AND payload::jsonb->>'orderId'=?",BrokerConfig.ORDERS,id.toString());
    log.info("requestId={} REPLAY orderId={}",rid,id);return Map.of("orderId",id,"replay","scheduled");
  }
}