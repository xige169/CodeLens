package com.aijudge.user;

import com.fasterxml.jackson.annotation.JsonIgnore;

public record User(long id, String username, @JsonIgnore String passwordHash, String role, boolean enabled) {
    public boolean teacher() {
        return "TEACHER".equals(role);
    }
}
