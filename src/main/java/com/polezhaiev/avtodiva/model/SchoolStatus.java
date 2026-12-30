package com.polezhaiev.avtodiva.model;

/** Users of a school that is not ACTIVE can neither log in nor use the API. */
public enum SchoolStatus {
    /** Registered, waits for activation. */
    PENDING,
    ACTIVE,
    BLOCKED
}
