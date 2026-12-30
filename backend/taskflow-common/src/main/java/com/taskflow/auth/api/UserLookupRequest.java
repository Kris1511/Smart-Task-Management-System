package com.taskflow.auth.api;

import java.util.List;

import com.taskflow.common.internal.IdBatches;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Body of {@code POST /internal/users/lookup}: the IDs to look up, at most {@value #MAX_IDS} per call. */
public record UserLookupRequest(@NotNull @Size(max = UserLookupRequest.MAX_IDS) List<@NotNull Long> ids) {

	public static final int MAX_IDS = IdBatches.MAX_IDS;
}
