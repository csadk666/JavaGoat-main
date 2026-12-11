import http from 'k6/http';
import { check } from 'k6';
import { Rate } from 'k6/metrics';

const base = (__ENV.TEST_BASE_URL || 'http://127.0.0.1:18080')
    .replace(/\/$/, '');

const session = __ENV.TEST_SESSION_ID;
const ticketId = __ENV.TEST_TICKET_ID;
const ticketMarker = __ENV.TEST_TICKET_MARKER;
const totalRate = Number(__ENV.TOTAL_RATE || 10);

if (!session || !ticketId || !ticketMarker) {
    throw new Error('请设置会话、工单ID和工单内容标记');
}
if (!Number.isInteger(totalRate) || totalRate < 5 || totalRate % 5 !== 0) {
    throw new Error('TOTAL_RATE 请使用5的正整数倍');
}

const businessSuccess = new Rate('business_success');

function scenario(exec, rate) {
    return {
        executor: 'constant-arrival-rate',
        exec,
        rate,
        timeUnit: '1s',
        duration: __ENV.DURATION || '5m',
        preAllocatedVUs: 10,
        maxVUs: 50,
    };
}

export const options = {
    scenarios: {
        assets: scenario('assets', totalRate * 0.8),
        ticket: scenario('ticket', totalRate * 0.2),
    },
    thresholds: {
        'http_req_duration{biz:assets}': ['p(95)<500', 'p(99)<1000'],
        'http_req_duration{biz:ticket}': ['p(95)<500', 'p(99)<1000'],
        'business_success{biz:assets}': ['rate>=0.99'],
        'business_success{biz:ticket}': ['rate>=0.99'],
        http_req_failed: ['rate<0.01'],
        dropped_iterations: ['count==0'],
    },
};

function request(path, biz) {
    return http.get(`${base}${path}`, {
        headers: { Cookie: `JSESSIONID=${session}` },
        redirects: 0,
        timeout: '3s',
        tags: { biz, name: biz },
    });
}

function assetsCorrect(response) {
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

function ticketCorrect(response) {
    return response.status === 200
        && response.html().find('.layui-card-header')
            .toArray()
            .some(header => header.text().includes(ticketMarker));
}

export function setup() {
    const asset = request(
        '/assets?owner=perf-owner-001&orderBy=id', 'assets'
    );
    const ticket = request(
        `/tickets/${encodeURIComponent(ticketId)}`, 'ticket'
    );

    if (!assetsCorrect(asset) || !ticketCorrect(ticket)) {
        throw new Error('预检失败：检查会话、资产数据和工单内容标记');
    }
}

export function assets() {
    const response = request(
        '/assets?owner=perf-owner-001&orderBy=id', 'assets'
    );

    const ok = check(response, {
        '资产内容正确': r => assetsCorrect(r),
    });

    businessSuccess.add(ok, { biz: 'assets' });
}

export function ticket() {
    const response = request(
        `/tickets/${encodeURIComponent(ticketId)}`, 'ticket'
    );

    const ok = check(response, {
        '工单内容正确': r => ticketCorrect(r),
    });

    businessSuccess.add(ok, { biz: 'ticket' });
}