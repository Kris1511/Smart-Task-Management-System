package com.taskflow.common.files;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.NoRepositoryBean;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

/** Deleted attachments are never returned. */
@NoRepositoryBean
public interface AttachmentRepository<A extends Attachment> extends JpaRepository<A, Long> {

	List<A> findByItemIdAndDeletedAtIsNullOrderByUploadedAtDescIdDesc(long itemId);

	long countByItemIdAndDeletedAtIsNull(long itemId);

	Optional<A> findByIdAndItemIdAndDeletedAtIsNull(long id, long itemId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select a from #{#entityName} a where a.id = :id and a.itemId = :itemId and a.deletedAt is null")
	Optional<A> findForChange(@Param("id") long id, @Param("itemId") long itemId);
}
