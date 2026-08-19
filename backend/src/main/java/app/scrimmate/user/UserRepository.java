package app.scrimmate.user;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    /**
     * Case-insensitive lookup, matching the {@code LOWER(email)} unique index.
     * Foo@x.com and foo@x.com are the same account.
     */
    @Query("SELECT u FROM User u WHERE LOWER(u.email) = LOWER(:email)")
    Optional<User> findByEmailIgnoreCase(@Param("email") String email);

    @Query("SELECT COUNT(u) > 0 FROM User u WHERE LOWER(u.email) = LOWER(:email)")
    boolean existsByEmailIgnoreCase(@Param("email") String email);

    Optional<User> findByVerificationToken(String verificationToken);

    /**
     * Looked up by Google's immutable {@code sub} claim, never by email — a
     * Google account's address can change while {@code sub} cannot, so linking
     * on email would eventually resolve to the wrong person.
     */
    Optional<User> findByGoogleSubject(String googleSubject);
}
