import http from 'k6/http';
import { check } from 'k6';
import { Rate } from 'k6/metrics';
import exec from 'k6/execution';

const base = 'http://127.0.0.1:18080';
const session = __ENV.TEST_SESSION_ID;
const username = __ENV.TEST_USERNAME || 'test';
const productId = Number(__ENV.TEST_PRODUCT_ID);
const runId = __ENV.RUN_ID;
const duration = __ENV.DURATION || '30s';

if (!session) throw new Error('请设置 TEST_SESSION_ID');
if (!Number.isSafeInteger(productId) || productId <= 0) {
    throw new Error('TEST_PRODUCT_ID 必须是实际商品 ID');
}
if (!runId || !/^[A-Za-z0-9_-]{1,32}$/.test(runId)) {
    throw new Error('RUN_ID 请使用 1–32 位字母、数字、下划线或短横线');
}

const querySuccess = new Rate('query_business_success');
const orderSuccess = new Rate('order_business_success');

export const options = {
    scenarios: {
        query: {
            executor: 'constant-arrival-rate',
            exec: 'queryUser',
            rate: 8,
            timeUnit: '1s',
            duration,
            preAllocatedVUs: 10,
            maxVUs: 30,
        },
        order: {
            executor: 'constant-arrival-rate',
            exec: 'createOrder',
            rate: 2,
            timeUnit: '1s',
            duration,
            preAllocatedVUs: 10,
            maxVUs: 30,
        },
    },
    thresholds: {
        'http_req_duration{scenario:query}': ['p(95)<500', 'p(99)<1000'],
        'http_req_duration{scenario:order}': ['p(95)<500', 'p(99)<1000'],
        'http_req_failed{scenario:query}': ['rate<0.01'],
        'http_req_failed{scenario:order}': ['rate<0.01'],
        query_business_success: ['rate>=0.99'],
        order_business_success: ['rate>=0.99'],
        'dropped_iterations{scenario:query}': ['count==0'],
        'dropped_iterations{scenario:order}': ['count==0'],
    },
};

function params(name) {
    return {
        headers: { Cookie: `JSESSIONID=${session}` },
        redirects: 0,
        timeout: '3s',
        tags: { name },
    };
}

function json(response) {
    try {
        return response.json();
    } catch (_) {
        return null;
    }
}

export function queryUser() {
    const response = http.get(
        `${base}/logic/idor/horizontal/safe?username=${encodeURIComponent(username)}`,
        params('query-user')
    );
    const body = json(response);

    const ok = check(response, {
        '查询 HTTP 200': r => r.status === 200,
        '查询业务成功': () => body !== null && body.code === 0,
    });
    querySuccess.add(ok);
}

export function createOrder() {
    const key =
        `${runId}_${exec.scenario.name}_${exec.scenario.iterationInTest}`;

    const requestParams = params('create-order');
    requestParams.headers['Idempotency-Key'] = key;
    requestParams.headers['Content-Type'] =
        'application/x-www-form-urlencoded';

    const response = http.post(
        `${base}/learning/orders`,
        `productId=${productId}&quantity=1`,
        requestParams
    );
    const body = json(response);
    const data = body && body.data;

    const ok = check(response, {
        '下单 HTTP 200': r => r.status === 200,
        '下单业务成功': () =>
            body !== null &&
            body.code === 0 &&
            data != null &&
            Number.isSafeInteger(data.orderId) &&
            data.orderId > 0 &&
            data.productId === productId &&
            data.quantity === 1 &&
            data.status === 'SUCCESS',
    });
    orderSuccess.add(ok);
}