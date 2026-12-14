package org.example.supplier;
import java.io.IOException;
import java.util.UUID;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
@Component
public class RequestIdFilter extends OncePerRequestFilter {
  private static final org.slf4j.Logger log=LoggerFactory.getLogger(RequestIdFilter.class);
  protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain) throws ServletException,IOException {
    String id=req.getHeader("X-Request-ID");
    if(id==null || !id.matches("[A-Za-z0-9._-]{1,100}")) id=UUID.randomUUID().toString();
    res.setHeader("X-Request-ID",id);
    log.info("requestId={} HTTP {} {}",id,req.getMethod(),req.getRequestURI());
    chain.doFilter(req,res);
  }
}