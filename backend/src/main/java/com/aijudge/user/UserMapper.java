package com.aijudge.user;

import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface UserMapper {
    User byName(String username);
    void create(String username, String hash, String role);
}
