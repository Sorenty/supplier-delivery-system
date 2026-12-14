package org.example.supplier;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
@RestController
@RequestMapping("/api/suppliers")
public class SupplierController {
  private final JdbcTemplate db;
  public SupplierController(JdbcTemplate db){this.db=db;}
  @GetMapping public List<Map<String,Object>> suppliers(){return db.queryForList("SELECT * FROM suppliers ORDER BY id");}
  @GetMapping("/products") public List<Map<String,Object>> products(){return db.queryForList("SELECT * FROM products ORDER BY id");}
  public record Availability(long productId,boolean available,int stock){}
  @GetMapping("/products/{id}/availability") public Availability availability(@PathVariable long id,@RequestParam int quantity){
    if(quantity<=0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Quantity must be positive");
    var rows=db.query("SELECT stock FROM products WHERE id=?",(rs,n)->rs.getInt(1),id);
    if(rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Product not found");
    int stock=rows.getFirst(); return new Availability(id,stock>=quantity,stock);
  }
}