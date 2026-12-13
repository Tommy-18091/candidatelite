package com.candidatelite.service;

import java.util.List;

/** One page of results plus the total count. */
public record PageResult<T>(List<T> items, int page, int size, long total) {
}
