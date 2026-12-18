package com.taskflow.common.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import com.taskflow.common.error.Exceptions.BadRequestException;

class PageQueryTest {

	private static final Set<String> SORTABLE = Set.of("name", "createdAt");
	private static final Sort DEFAULT = Sort.by("name");

	@Test
	void buildsPageWithWhitelistedSortAndIdTiebreak() {
		PageRequest request = PageQuery.of(2, 10, "createdAt,DESC", SORTABLE, DEFAULT);

		assertThat(request.getPageNumber()).isEqualTo(2);
		assertThat(request.getPageSize()).isEqualTo(10);
		assertThat(request.getSort()).isEqualTo(Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by("id")));
		assertThat(PageQuery.of(0, 1, null, SORTABLE, DEFAULT).getSort()).isEqualTo(DEFAULT.and(Sort.by("id")));
	}

	@Test
	void rejectsUnknownSortBadDirectionAndOutOfRangePaging() {
		assertThatThrownBy(() -> PageQuery.of(0, 10, "password", SORTABLE, DEFAULT))
				.isInstanceOf(BadRequestException.class).hasMessage("Cannot sort by 'password'.");
		assertThatThrownBy(() -> PageQuery.of(0, 10, "name,up", SORTABLE, DEFAULT)).isInstanceOf(BadRequestException.class);
		assertThatThrownBy(() -> PageQuery.of(-1, 10, null, SORTABLE, DEFAULT)).isInstanceOf(BadRequestException.class);
		assertThatThrownBy(() -> PageQuery.of(0, 0, null, SORTABLE, DEFAULT)).isInstanceOf(BadRequestException.class);
		assertThatThrownBy(() -> PageQuery.of(0, 101, null, SORTABLE, DEFAULT)).isInstanceOf(BadRequestException.class);
	}

	@Test
	void mapsApiSortNamesToEntityProperties() {
		Map<String, String> sortable = Map.of("priority", "priorityRank");

		assertThat(PageQuery.of(0, 10, "priority,desc", sortable, DEFAULT).getSort())
				.isEqualTo(Sort.by(Sort.Direction.DESC, "priorityRank").and(Sort.by("id")));
		// Only the API name is accepted, not the internal property.
		assertThatThrownBy(() -> PageQuery.of(0, 10, "priorityRank", sortable, DEFAULT))
				.isInstanceOf(BadRequestException.class).hasMessage("Cannot sort by 'priorityRank'.");
	}

	@Test
	void escapesLikeWildcards() {
		assertThat(PageQuery.likePattern("  50%_Off\\ ")).isEqualTo("%50\\%\\_off\\\\%");
		assertThat(PageQuery.likePattern(" ")).isNull();
		assertThat(PageQuery.likePattern(null)).isNull();
	}
}
