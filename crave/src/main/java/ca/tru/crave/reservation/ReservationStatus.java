package ca.tru.crave.reservation;

import java.util.EnumSet;
import java.util.Set;

public enum ReservationStatus {
    CONFIRMED,
    SEATED,
    COMPLETED,
    CANCELLED,
    NO_SHOW;

    /** Statuses that occupy a table's time window. */
    public static final Set<ReservationStatus> BLOCKING = EnumSet.of(CONFIRMED, SEATED);
}
