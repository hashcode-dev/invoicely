package com.hashcode.invoicely.dto.admin;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CustomerTeamMemberDto {

    @JsonProperty("user_id")
    private UUID userId;

    @JsonProperty("first_name")
    private String firstName;

    @JsonProperty("last_name")
    private String lastName;

    private String email;
    private String phone;
    private String role;

    @JsonProperty("is_owner")
    private boolean isOwner;

    @JsonProperty("is_admin")
    private boolean isAdmin;

    @JsonProperty("is_locked")
    private boolean isLocked;

    private long permissions;

    @JsonProperty("created_at")
    private Long createdAt;
}
