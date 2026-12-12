package com.adventcalendar.model;

/** The state of a calendar door for a specific player. */
public enum DoorState {
    /** The day has been reached and not claimed yet. */
    AVAILABLE,
    /** The day has not been reached yet. */
    LOCKED,
    /** The player already claimed this day. */
    CLAIMED
}
