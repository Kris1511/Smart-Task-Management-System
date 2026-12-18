package com.taskflow.project.api;

/**
 * Published, inside the removing transaction, after a user is removed from a project. Listeners must
 * not call back into membership changes. In Phase 8 this becomes a message or an internal REST call.
 */
public record ProjectMemberRemovedEvent(long projectId, long userId, long removedByUserId) {
}
