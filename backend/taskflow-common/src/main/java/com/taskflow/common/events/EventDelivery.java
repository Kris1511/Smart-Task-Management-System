package com.taskflow.common.events;

/** Takes an event to the notification service. */
public interface EventDelivery {

	/**
	 * Returns once the event has been dealt with; throws if that is not certain. The caller then repeats it with the same
	 * {@code eventId}, by which the receiver recognises an event it already knows.
	 */
	void deliver(String eventId, EventKind kind, String json);
}
