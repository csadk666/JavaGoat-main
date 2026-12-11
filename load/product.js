import http from 'k6/http';
import { check } from 'k6';
import { Rate } from 'k6/metrics';

const base = 'http://127.0.0.1:18080';
const session = __ENV.TEST_SESSION_ID;
const username = __ENV.TEST_USERNAME || 'admin';
const rate = Number(__ENV.RATE || '1');

if (!session) {
    throw new Error('请设置 TEST_SESSION_ID');
}

const businessSuccess = new Rate('business_success');

export const options = {
    scenarios: {
        query: {
            executor: 'constant-arrival-rate',
            rate,
            timeUnit: '1s',
            duration: __ENV.DURATION || '1m',
            preAllocatedVUs: 5,
            maxVUs: 30,
        },
    },
    summaryTrendStats: ['avg', 'med', 'p(95)', 'p(99)', 'max'],
    thresholds: {
        http_req_duration: ['p(95)<500', 'p(99)<1000'],
        http_req_failed: ['rate<0.01'],
        business_success: ['rate>=0.99'],
        dropped_iterations: ['count==0'],
    },
};

export default function () {
    const response = http.get(
        `${base}/logic/idor/horizontal/safe?username=${encodeURIComponent(username)}`,
        {
            headers: { Cookie: `JSESSIONID=${session}` },
            redirects: 0,
            timeout: '3s',
            tags: { name: 'user-query' },
        }
    );

    let body = null;
    try {
        body = response.json();
    } catch (_) {}

    const ok = check(response, {
        'HTTP 200': r => r.status === 200,
        '业务成功': () => body !== null && body.code === 0,
    });

    businessSuccess.add(ok);
}