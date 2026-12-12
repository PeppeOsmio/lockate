package com.peppeosmio.lockate.jobs.dto;

import org.springframework.aot.hint.annotation.RegisterReflectionForBinding;

/**
 * What a retention run deleted. Registered here because the controller answers it as {@code
 * ResponseEntity<?>}, which the native image can't follow.
 */
@RegisterReflectionForBinding
public record RetentionRunDto(long deletedLocations, long deletedInvites) {}
