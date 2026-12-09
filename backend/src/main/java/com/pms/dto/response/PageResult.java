package com.pms.dto.response;

import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.Page;

/** 统一分页返回体。 */
public record PageResult<T>(List<T> list, long total, int page, int pageSize, int totalPages) {

    public static <E, T> PageResult<T> of(Page<E> source, Function<E, T> mapper) {
        return new PageResult<>(
                source.getContent().stream().map(mapper).toList(),
                source.getTotalElements(),
                source.getNumber() + 1,
                source.getSize(),
                source.getTotalPages());
    }
}