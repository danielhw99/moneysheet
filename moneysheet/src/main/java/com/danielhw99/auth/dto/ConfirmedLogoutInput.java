package com.danielhw99.auth.dto;
import com.danielhw99.common.api.ApiId;
import jakarta.validation.constraints.NotNull;
public record ConfirmedLogoutInput(@NotNull ApiId expectedUserId) { }
