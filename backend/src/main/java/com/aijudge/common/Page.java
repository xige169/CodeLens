package com.aijudge.common;

import java.util.List;

public record Page<T>(int page, int pageSize, long total, List<T> items) {}
