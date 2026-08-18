package app.scrimmate.sport;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SportAliasRepository extends JpaRepository<SportAlias, Long> {

    Optional<SportAlias> findByAliasSlug(String aliasSlug);

    List<SportAlias> findBySportId(Long sportId);

    boolean existsByAliasSlug(String aliasSlug);
}
