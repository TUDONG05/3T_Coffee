package threet.coffee.catalog.config;

import java.io.Serializable;
import java.util.List;

public record AuthUser(Long id, String name, String email, List<String> roles) implements Serializable {
}
