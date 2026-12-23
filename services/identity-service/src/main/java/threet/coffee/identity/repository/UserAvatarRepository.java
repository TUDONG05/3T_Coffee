package threet.coffee.identity.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import threet.coffee.identity.entity.UserAvatar;

public interface UserAvatarRepository extends JpaRepository<UserAvatar, Long> {
}
