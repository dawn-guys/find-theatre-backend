package com.dawnguys.findtheatre.notification;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface DeviceTokenRepository extends JpaRepository<DeviceToken, Long> {

	@EntityGraph(attributePaths = "user")
	List<DeviceToken> findByUserIdIn(Collection<Long> userIds);

	@EntityGraph(attributePaths = "user")
	List<DeviceToken> findByIdGreaterThanOrderByIdAsc(Long lastId, Pageable pageable);

	@Transactional
	@Modifying
	@Query("""
			delete from DeviceToken d
			where d.id = :id and d.user.id = :userId and d.lastRegisteredAt = :lastRegisteredAt
			""")
	int deleteIfRegistrationMatches(@Param("id") Long id, @Param("userId") Long userId,
			@Param("lastRegisteredAt") LocalDateTime lastRegisteredAt);

	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from DeviceToken d where d.token in :tokens")
	int deleteByTokens(@Param("tokens") Collection<String> tokens);

	// 같은 사용자의 동시 등록은 순서대로 처리해 등록과 개수 제한을 한 트랜잭션에서 지킨다.
	@Query(value = "select id from users where id = :userId for no key update", nativeQuery = true)
	Optional<Long> lockOwner(@Param("userId") Long userId);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(value = """
			insert into device_tokens (user_id, token, last_registered_at, created_at, updated_at)
			values (:userId, :token, :now, :now, :now)
			on conflict (token) do update
			set user_id = excluded.user_id,
				last_registered_at = excluded.last_registered_at,
				updated_at = excluded.updated_at
			""", nativeQuery = true)
	void upsert(@Param("userId") Long userId, @Param("token") String token, @Param("now") LocalDateTime now);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(value = """
			delete from device_tokens
			where user_id = :userId and id in (
				select id from device_tokens
				where user_id = :userId
				order by last_registered_at desc, id desc
				offset :maxTokens
			)
			""", nativeQuery = true)
	void deleteExcessTokens(@Param("userId") Long userId, @Param("maxTokens") int maxTokens);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from DeviceToken d where d.user.id = :userId and d.token = :token")
	void deleteForOwner(@Param("userId") Long userId, @Param("token") String token);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from DeviceToken d where d.lastRegisteredAt < :cutoff")
	int deleteLastRegisteredBefore(@Param("cutoff") LocalDateTime cutoff);
}
