package org.example.delivery;
import java.util.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.*;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
@Service
public class DeliveryStore {
  private static final Logger log=LoggerFactory.getLogger(DeliveryStore.class);
  private final JdbcTemplate db;private final ObjectMapper json;private final Outbox outbox;
  public DeliveryStore(JdbcTemplate db,ObjectMapper json,Outbox outbox){this.db=db;this.json=json;this.outbox=outbox;}
  @Transactional @RabbitListener(queues=BrokerConfig.ORDERS)
  public void receive(String payload) throws Exception {
    var e=json.readValue(payload,Events.OrderCreated.class);UUID id=UUID.randomUUID();
    int inserted=db.update("INSERT INTO deliveries(id,order_id,address,status,version) VALUES(?,?,?,'DELIVERY_CREATED',1) ON CONFLICT(order_id) DO NOTHING",id,e.orderId(),e.address());
    if(inserted==0){log.info("requestId={} DUPLICATE ignored queue={} eventId={} orderId={}",e.requestId(),BrokerConfig.ORDERS,e.eventId(),e.orderId());return;}
    emit(e.orderId(),"DELIVERY_CREATED",1,e.requestId());
    log.info("requestId={} CONSUMED queue={} eventId={} orderId={} deliveryId={}",e.requestId(),BrokerConfig.ORDERS,e.eventId(),e.orderId(),id);
  }
  public List<Map<String,Object>> list(){return db.queryForList("SELECT * FROM deliveries ORDER BY updated_at DESC");}
  public Map<String,Object> byOrder(UUID id){var rows=db.queryForList("SELECT * FROM deliveries WHERE order_id=?",id);if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Delivery not created yet");return rows.getFirst();}
  static int nextVersion(int current,String status){return switch(status){case "IN_TRANSIT"->current==1?2:-1;case "DELIVERED"->current==2?3:-1;default->-1;};}
  @Transactional public Map<String,Object> change(UUID id,String status,String rid){
    var rows=db.queryForList("SELECT * FROM deliveries WHERE id=? FOR UPDATE",id);if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Delivery not found");
    var row=rows.getFirst();int current=((Number)row.get("version")).intValue();
    if(status.equals(row.get("status")))return row;
    int version=nextVersion(current,status);if(version<0)throw new ResponseStatusException(HttpStatus.CONFLICT,"Invalid delivery status transition");
    UUID orderId=(UUID)row.get("order_id");
    db.update("UPDATE deliveries SET status=?,version=?,updated_at=now() WHERE id=?",status,version,id);
    emit(orderId,status,version,rid);log.info("requestId={} deliveryId={} status={}",rid,id,status);return byOrder(orderId);
  }
  private void emit(UUID orderId,String status,int version,String rid){UUID eid=UUID.randomUUID();outbox.add(eid,BrokerConfig.STATUS,new Events.DeliveryStatusChanged(eid,orderId,status,version,rid),rid);}
}