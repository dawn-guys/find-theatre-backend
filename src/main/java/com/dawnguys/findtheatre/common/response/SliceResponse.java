package com.dawnguys.findtheatre.common.response;

import java.util.List;
import org.springframework.data.domain.Slice;

/**
 * 무한 스크롤용 페이징 응답. 총 개수(count 쿼리)를 내지 않으므로 totalElements/totalPages가 없고,
 * 다음 페이지 존재 여부만 알려준다.
 */
public record SliceResponse<T>(
		List<T> content,
		int page,
		int size,
		boolean hasNext) {

	public static <T> SliceResponse<T> from(Slice<T> slice) {
		return new SliceResponse<>(slice.getContent(), slice.getNumber(), slice.getSize(), slice.hasNext());
	}
}
