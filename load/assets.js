import http from 'k6/http';
import { check } from 'k6';
import { Rate } from 'k6/metrics';

const base = (__ENV.TEST_BASE_URL || 'http://127.0.0.1:18080')
    .replace(/\/$/, '');
const session = __ENV.TEST_SESSION_ID;
const rate = Number(__ENV.RATE || 5);

if (!session) throw new Error('TEST_SESSION_ID is required');
if (!Number.isInteger(rate) || rate <= 0) {
    throw new Error('RATE must be a positive integer');
}

const businessSuccess = new Rate('business_success');

export const options = {
    scenarios: {
        assets: {
            executor: 'constant-arrival-rate',
            rate,
            timeUnit: '1s',
            duration: __ENV.DURATION || '2m',
            preAllocatedVUs: 10,
            maxVUs: 50,
        },
    },
    thresholds: {
        http_req_duration: ['p(95)<500', 'p(99)<1000'],
        http_req_failed: ['rate<0.01'],
        business_success: ['rate>=0.99'],
        dropped_iterations: ['count==0'],
    },
};

function queryAssets() {
    return http.get(
        `${base}/assets?owner=perf-owner-001&orderBy=id`,
        {
            headers: { Cookie: `JSESSIONID=${session}` },
            redirects: 0,
            timeout: '3s',
            tags: { name: 'assets-owner-query' },
        }
    );
}

function correct(response) {
    if (response.status !== 200) return false;

    const rows = response.html().find('tbody tr');
    const owners = rows.find('td:nth-child(4)').toArray();
    const ids = rows.find('td:nth-child(1)').toArray()
        .map(cell => Number(cell.text().trim()));

    return rows.size() === 100
        && owners.every(cell => cell.text().trim() === 'perf-owner-001')
        && ids.every((id, i) =>
            Number.isInteger(id) && (i === 0 || id > ids[i - 1]));
}

export function setup() {
    if (!correct(queryAssets())) {
        throw new Error('预检失败：请检查登录会话、数据条数和页面内容');
    }
}

export default function () {
    const response = queryAssets();

    const ok = check(response, {
        'HTTP 200': r => r.status === 200,
        '100条资产、负责人正确、ID升序': r => correct(r),
    });

    businessSuccess.add(ok);
}