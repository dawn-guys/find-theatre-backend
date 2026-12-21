package com.dawnguys.findtheatre.theatre;

import java.util.Map;

/**
 * 사용자가 입력한 지역 표기를 DB에 저장된 시·도 표기(서울, 경기, 경남 ...)에 맞춘다.
 * 저장된 값이 검색어를 포함하는지로 비교하므로, "서울시"나 "경기도"처럼 저장된 값보다 긴 표기를 줄여 준다.
 */
public final class RegionKeywordNormalizer {
	
	private static final Map<String, String> ALIASES = Map.ofEntries(
		Map.entry("서울특별시", "서울"),
			Map.entry("서울시", "서울"),
			Map.entry("부산광역시", "부산"),
			Map.entry("부산시", "부산"),
			Map.entry("대구광역시", "대구"),
			Map.entry("대구시", "대구"),
			Map.entry("인천광역시", "인천"),
			Map.entry("인천시", "인천"),
			Map.entry("대전광역시", "대전"),
			Map.entry("대전시", "대전"),
			Map.entry("울산광역시", "울산"),
			Map.entry("울산시", "울산"),
			Map.entry("광주광역시", "광주"),
			Map.entry("세종특별자치시", "세종"),
			Map.entry("세종시", "세종"),
			Map.entry("경기도", "경기"),
			Map.entry("강원도", "강원"),
			Map.entry("강원특별자치도", "강원"),
			Map.entry("충청북도", "충북"),
			Map.entry("충청남도", "충남"),
			Map.entry("전라북도", "전북"),
			Map.entry("전북특별자치도", "전북"),
			Map.entry("전라남도", "전남"),
			Map.entry("경상북도", "경북"),
			Map.entry("경상남도", "경남"),
			Map.entry("제주도", "제주"),
			Map.entry("제주특별자치도", "제주"));
	
	private RegionKeywordNormalizer() {
	}

	/** 공백을 지운 검색어를 받아, 알려진 긴 표기면 DB 표기로 바꾸고 아니면 그대로 돌려준다. */
	static String normalize(String keyword) {
		return ALIASES.getOrDefault(keyword, keyword);
	}

		/**
	 * 주소의 앞 두 단어로 [시·도, 구·군]을 만든다. 예: "경상남도 창원시 성산구 ..." -> ["경남", "창원시"].
	 * 시·도를 알아볼 수 없으면 둘 다 null이다.
	 */
	public static String[] sidoGugunFromAddress(String address) {
		if (address == null) {
			return new String[] {null, null};
		}
		String[] words = address.trim().split("\\s+");
		String sido =ALIASES.get(words[0]);
		if (sido == null) {
			return new String[] {null, null};
		}
		// KOPIS는 광주와 전남을 "전남광주" 하나로 준다. 같은 표기로 맞춘다.
		if (sido.equals("광주") || sido.equals("전남")) {
			sido = "전남광주";
		}
		String gugun = words.length > 1 && isGugun(words[1]) ? words[1] : null;
		return new String[] {sido, gugun};
	}

	private static boolean isGugun(String word) {
		return word.endsWith("시") || word.endsWith("군") || word.endsWith("구");
	}
}
