package com.peppeosmio.lockate.jobs.dto;

import org.springframework.aot.hint.annotation.RegisterReflectionForBinding;

/**
 * How many members a presence run announced offline. Registered here because the controller answers
 * it as {@code ResponseEntity<?>}, which the native image can't follow.
 */
@RegisterReflectionForBinding
public record PresenceRunDto(int wentOffline) {}
