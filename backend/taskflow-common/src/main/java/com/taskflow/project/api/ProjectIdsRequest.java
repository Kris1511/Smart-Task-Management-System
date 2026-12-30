package com.taskflow.project.api;

import java.util.List;

import com.taskflow.common.internal.IdBatches;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** The projects an internal lookup is about, at most {@value IdBatches#MAX_IDS} per call. */
public record ProjectIdsRequest(@NotNull @Size(max = IdBatches.MAX_IDS) List<@NotNull Long> projectIds) {
}
