package app.scrimmate.sport;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface SportFormatRepository extends JpaRepository<SportFormat, Long> {

    List<SportFormat> findBySportIdOrderBySortOrderAsc(Long sportId);

    List<SportFormat> findBySportIdInOrderBySortOrderAsc(List<Long> sportIds);

    Optional<SportFormat> findBySportIdAndDefaultFormatTrue(Long sportId);

    boolean existsBySportIdAndNameIgnoreCase(Long sportId, String name);

    @Modifying
    @Query("UPDATE SportFormat f SET f.sportId = :targetId WHERE f.sportId = :sourceId")
    int repointToSport(@Param("sourceId") Long sourceId, @Param("targetId") Long targetId);
}
