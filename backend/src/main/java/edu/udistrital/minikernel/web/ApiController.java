package edu.udistrital.minikernel.web;

import edu.udistrital.minikernel.persistence.JdbcPersistence;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Adaptador Spring: delega toda peticion /api/** en {@link Api}. */
@RestController
public class ApiController {
    private final Api api = new Api(new JdbcPersistence("jdbc:h2:file:./data/minikernel"));

    @RequestMapping("/api/**")
    public ResponseEntity<String> handle(HttpServletRequest req, @RequestBody(required = false) String body,
                                         @RequestHeader(value = "X-Session", required = false) String session) {
        Api.Result r = api.handle(req.getMethod(), req.getRequestURI(), body, session);
        return ResponseEntity.status(HttpStatusCode.valueOf(r.status)).contentType(MediaType.APPLICATION_JSON).body(r.json);
    }
}
