package org.example.delivery;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.slf4j.*;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
@Component
public class Outbox {
  private static final Logger log=LoggerFactory.getLogger(Outbox.class);
  private final JdbcTemplate db; private final ObjectMapper json; private final RabbitTemplate rabbit;
  public Outbox(JdbcTemplate db,ObjectMapper json,RabbitTemplate rabbit){this.db=db;this.json=json;this.rabbit=rabbit;}
  // Called inside the business transaction, so state and event commit together.
  public void add(UUID eventId,String queue,Object event,String requestId){
    try{db.update("INSERT INTO outbox(event_id,queue,payload,request_id) VALUES(?,?,?,?)",eventId,queue,json.writeValueAsString(event),requestId);}
    catch(JsonProcessingException e){throw new IllegalArgumentException("Cannot encode event",e);}
  }
  record Pending(long seq,UUID eventId,String queue,String payload,String requestId){}
  @Scheduled(fixedDelay=1000)
  public void publish(){
    var rows=db.query("SELECT seq,event_id,queue,payload,request_id FROM outbox WHERE published=false ORDER BY seq LIMIT 20",(rs,n)->new Pending(rs.getLong(1),rs.getObject(2,UUID.class),rs.getString(3),rs.getString(4),rs.getString(5)));
    for(var p:rows){
      try{
        var cd=new CorrelationData(p.eventId().toString());
        rabbit.convertAndSend("",p.queue(),p.payload(),m->{m.getMessageProperties().setHeader("X-Request-ID",p.requestId());m.getMessageProperties().setMessageId(p.eventId().toString());return m;},cd);
        var confirm=cd.getFuture().get(3,TimeUnit.SECONDS);
        if(!confirm.isAck() || cd.getReturned()!=null) throw new IllegalStateException("Broker nack or unroutable");
        db.update("UPDATE outbox SET published=true WHERE seq=?",p.seq());
        log.info("requestId={} PUBLISHED queue={} eventId={}",p.requestId(),p.queue(),p.eventId());
      }catch(Exception ex){log.warn("requestId={} OUTBOX RETRY queue={} cause={}",p.requestId(),p.queue(),ex.toString());break;}
    }
  }
}