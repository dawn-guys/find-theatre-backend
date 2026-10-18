// 개발 서버 성능 기준선(04 F·G의 P). 비로그인 조회 API만 부른다(KOPIS API·쓰기 API는 부르지 않는다).
// 동시 사용자 1명 1분 → 10명 1분. 사용자마다 요청 사이에 1초 쉰다(사람이 화면을 보는 시간).
// 실행(설치 없이 Docker): docker run --rm -i -e BASE_URL=https://<도메인> grafana/k6:1.3.0 run - < perf/k6/baseline.js
// 대상(BASE_URL)은 반드시 넘긴다. 기본값을 두면 저장소를 받은 누구나 그대로 실행해 우리 서버에 부하를 줄 수 있다.
// 스크립트 확인: -e STAGE_SEC=10
import http from 'k6/http';
import { check, sleep } from 'k6';

const BASE_URL = __ENV.BASE_URL;
if (!BASE_URL) {
	throw new Error('대상 주소가 없습니다. -e BASE_URL=https://<도메인> 으로 넘기세요.');
}
const STAGE_SEC = Number(__ENV.STAGE_SEC || 60); // 단계 길이(초). 스크립트 확인용으로 줄일 때만 바꾼다.

const KEYWORDS = ['레', '사랑', '햄릿', '오페라', '콘서트', '뮤지컬', '김', '라이온'];
const STATES = ['ONGOING', 'UPCOMING'];
const FILTERS = [
	'genres=뮤지컬&areas=서울',
	'genres=연극&areas=서울&districts=종로구',
	'genres=연극&areas=부산',
	'areas=경기',
];
// 지도 화면의 보이는 영역(남서·북동 꼭짓점)과 사용자 위치
const MAP_VIEWS = [
	{ swLat: 37.45, swLng: 126.85, neLat: 37.65, neLng: 127.15, lat: 37.5665, lng: 126.978 }, // 서울 전체
	{ swLat: 37.57, swLng: 126.99, neLat: 37.59, neLng: 127.01, lat: 37.582, lng: 127.002 }, // 대학로
	{ swLat: 35.05, swLng: 128.95, neLat: 35.25, neLng: 129.2, lat: 35.1796, lng: 129.0756 }, // 부산
];

const pick = (list) => list[Math.floor(Math.random() * list.length)];
const query = (o) => Object.entries(o).map(([k, v]) => `${k}=${v}`).join('&');

// 화면에서 자주 쓰는 순서대로 비중을 둔다(합 100).
const REQUESTS = [
	{ name: 'search_keyword', weight: 30, path: () => `/api/performances/search?keyword=${encodeURIComponent(pick(KEYWORDS))}&page=0&size=20` },
	{ name: 'search_state', weight: 25, path: () => `/api/performances/search?state=${pick(STATES)}&page=0&size=20` },
	{ name: 'search_filter', weight: 15, path: () => `/api/performances/search?${encodeURI(pick(FILTERS))}&page=0&size=20` },
	{ name: 'map_theatres', weight: 20, path: () => `/api/theatres?${query(pick(MAP_VIEWS))}` },
	{ name: 'popular', weight: 10, path: () => '/api/performances/popular' },
];

const SCENARIOS = ['vu1', 'vu10'];

// 이름·단계별 결과를 요약에 따로 남기려고 항상 통과하는 기준을 건다(오늘은 합격 기준 없이 기준선만 잰다).
const thresholds = {};
for (const s of SCENARIOS) {
	for (const r of REQUESTS) {
		thresholds[`http_req_duration{scenario:${s},name:${r.name}}`] = ['p(95)>=0'];
		thresholds[`http_req_failed{scenario:${s},name:${r.name}}`] = ['rate>=0'];
	}
	thresholds[`http_req_duration{scenario:${s}}`] = ['p(95)>=0'];
	thresholds[`http_req_failed{scenario:${s}}`] = ['rate>=0'];
	thresholds[`http_reqs{scenario:${s}}`] = ['count>=0'];
}

export const options = {
	scenarios: {
		vu1: { executor: 'constant-vus', vus: 1, duration: `${STAGE_SEC}s` },
		vu10: { executor: 'constant-vus', vus: 10, duration: `${STAGE_SEC}s`, startTime: `${STAGE_SEC + 10}s` },
	},
	insecureSkipTLSVerify: __ENV.INSECURE === '1', // 격리 환경(자체 인증서) 확인용
	thresholds,
	summaryTrendStats: ['avg', 'med', 'p(95)', 'max'],
};

export default function () {
	let n = Math.random() * 100;
	const r = REQUESTS.find((x) => (n -= x.weight) < 0) || REQUESTS[0];
	const res = http.get(BASE_URL + r.path(), { tags: { name: r.name } });
	check(res, { '200': (x) => x.status === 200 });
	// 실패한 요청은 원인을 찾을 수 있게 종류·코드·시각을 남긴다(코드 0은 연결 실패).
	if (res.status !== 200) console.warn(`실패 ${r.name} ${res.status} ${res.error || ''} ${new Date().toISOString()}`);
	sleep(1);
}

// 단계·요청별 표를 출력한다.
export function handleSummary(data) {
	const m = data.metrics;
	const ms = (v) => (v === undefined ? '-' : `${Math.round(v)}ms`);
	const pct = (v) => (v === undefined ? '-' : `${(v * 100).toFixed(1)}%`);
	const lines = ['단계  요청             요청수  평균     중앙값   p95      최대     오류율'];
	for (const s of SCENARIOS) {
		const total = m[`http_reqs{scenario:${s}}`];
		for (const r of [...REQUESTS.map((x) => x.name), '전체']) {
			const key = r === '전체' ? `scenario:${s}` : `scenario:${s},name:${r}`;
			const d = m[`http_req_duration{${key}}`];
			const f = m[`http_req_failed{${key}}`];
			const count = r === '전체' ? (total ? total.values.count : 0) : (f ? f.values.passes + f.values.fails : 0);
			if (!d || !d.values || !count) continue; // 이 단계에서 한 번도 부르지 않은 요청
			lines.push([s.padEnd(5), r.padEnd(16), String(count).padStart(6), ms(d.values.avg).padStart(8), ms(d.values.med).padStart(8),
				ms(d.values['p(95)']).padStart(8), ms(d.values.max).padStart(8), pct(f && f.values.rate).padStart(7)].join(' '));
		}
	}
	return { stdout: lines.join('\n') + '\n' };
}
