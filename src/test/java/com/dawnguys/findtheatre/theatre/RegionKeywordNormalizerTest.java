package com.dawnguys.findtheatre.theatre;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * 사용자가 입력한 지역 표기가 DB의 시·도 표기(서울, 경기, 경남 ...)로 바뀌는지 확인한다.
 * DB 없이 도는 순수 단위 테스트다.
 */
class RegionKeywordNormalizerTest {

	@ParameterizedTest(name = "{0} -> {1}")
	@DisplayName("DB 표기보다 긴 시·도 표기는 DB 표기로 줄어든다")
	@CsvSource({
		"서울특별시, 서울",
		"서울시, 서울",
		"부산광역시, 부산",
		"부산시, 부산",
		"대구광역시, 대구",
		"대구시, 대구",
		"인천광역시, 인천",
		"인천시, 인천",
		"대전광역시, 대전",
		"대전시, 대전",
		"울산광역시, 울산",
		"울산시, 울산",
		"광주광역시, 전남광주",
		"세종특별자치시, 세종",
		"세종시, 세종",
		"경기도, 경기",
		"강원도, 강원",
		"강원특별자치도, 강원",
		"충청북도, 충북",
		"충청남도, 충남",
		"전라북도, 전북",
		"전북특별자치도, 전북",
		"전라남도, 전남광주",
		"전남광주통합특별시, 전남광주",
		"경상북도, 경북",
		"경상남도, 경남",
		"제주도, 제주",
		"제주특별자치도, 제주"
	})
	void normalize_longForm_returnsStoredForm(String input, String expected) {
		assertThat(RegionKeywordNormalizer.normalize(input)).isEqualTo(expected);
	}

	@ParameterizedTest(name = "{0} 은 그대로")
	@DisplayName("이미 DB 표기이거나 변환표에 없는 말은 그대로 돌려준다")
	@CsvSource({
		"서울",
		"경기",
		"경남",
		"강남구",
		"고양시",
		"강남역",
		"대학로"
	})
	void normalize_unknownKeyword_returnsSame(String input) {
		assertThat(RegionKeywordNormalizer.normalize(input)).isEqualTo(input);
	}

	@Test
	@DisplayName("광주시는 경기도 광주시일 수 있어 광주로 바꾸지 않는다")
	void normalize_gwangjuSi_isNotConverted() {
		assertThat(RegionKeywordNormalizer.normalize("광주시")).isEqualTo("광주시");
	}

	@Test
	@DisplayName("변환은 검색어 전체가 일치할 때만 한다 - 일부만 포함하면 그대로")
	void normalize_partialMatch_isNotConverted() {
		assertThat(RegionKeywordNormalizer.normalize("서울시청")).isEqualTo("서울시청");
		assertThat(RegionKeywordNormalizer.normalize("경기도청")).isEqualTo("경기도청");
	}

	@ParameterizedTest(name = "{0} -> {1} / {2}")
	@DisplayName("주소 앞 두 단어로 시·도와 구·군을 만든다")
	@CsvSource({
		"서울특별시 종로구 대학로10길 17 (동숭동), 서울, 종로구",
		"경기도 고양시 일산서구 킨텍스로 217-60 (대화동), 경기, 고양시",
		"경상남도 창원시 성산구 용지로169번길 11-13(용호동), 경남, 창원시",
		"부산광역시 동래구 온천장로 7 (온천동), 부산, 동래구",
		"경기도 광주시 경충대로 1, 경기, 광주시",
		"광주광역시 북구 첨단과기로 1, 전남광주, 북구",
		"전라남도 목포시 평화로 1, 전남광주, 목포시",
		"세종특별자치시 한누리대로 2130, 세종,"
	})
	void sidoGugunFromAddress_validAddress_returnsSidoAndGugun(String address, String sido, String gugun) {
		assertThat(RegionKeywordNormalizer.sidoGugunFromAddress(address)).containsExactly(sido, gugun);
	}

	@Test
	@DisplayName("세종처럼 둘째 단어가 도로명이면 구·군은 비운다")
	void sidoGugunFromAddress_roadNameAsSecondWord_gugunIsNull() {
		String[] result = RegionKeywordNormalizer.sidoGugunFromAddress("세종특별자치시 한누리대로 2130");

		assertThat(result[0]).isEqualTo("세종");
		assertThat(result[1]).isNull();
	}

	@Test
	@DisplayName("주소가 없거나 시·도를 알아볼 수 없으면 둘 다 null이다")
	void sidoGugunFromAddress_unknownAddress_returnsNulls() {
		assertThat(RegionKeywordNormalizer.sidoGugunFromAddress(null)).containsExactly(null, null);
		assertThat(RegionKeywordNormalizer.sidoGugunFromAddress("")).containsExactly(null, null);
		assertThat(RegionKeywordNormalizer.sidoGugunFromAddress("   ")).containsExactly(null, null);
		assertThat(RegionKeywordNormalizer.sidoGugunFromAddress("알 수 없는 주소 1")).containsExactly(null, null);
	}
}
