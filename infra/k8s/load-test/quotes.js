// Load on the two public endpoints that a customer uses before booking: two searches for each quote. The arrival rate
// is fixed (open model), so a slow service does not reduce the load and the queues show up in the latency.
// Each rate of RATES is a step, measured on its own.
import http from 'k6/http';
import { check } from 'k6';
import exec from 'k6/execution';

const BASE_URL = __ENV.BASE_URL || 'http://booking-service:8084';
const RATES = (__ENV.RATES || '100,150,200,300,400,500,600').split(',').map(Number);
const STEP_SECONDS = Number(__ENV.STEP_SECONDS || 30);
const PAUSE_SECONDS = 10;
const MAX_VUS = Number(__ENV.MAX_VUS || 200);

function step(rate, startSeconds, seconds, name) {
    return {
        executor: 'constant-arrival-rate',
        rate,
        timeUnit: '1s',
        startTime: `${startSeconds}s`,
        duration: `${seconds}s`,
        gracefulStop: '5s',
        preAllocatedVUs: Math.min(MAX_VUS, Math.max(20, rate)),
        maxVUs: MAX_VUS,
        tags: { step: name },
    };
}

const scenarios = {};
const thresholds = {};
let start = 0;
for (const rate of RATES) {
    const name = String(rate);
    scenarios[`rate_${rate}`] = step(rate, start, STEP_SECONDS, name);
    start += STEP_SECONDS + PAUSE_SECONDS;
    // These always pass: k6 only reports the metrics of a tag when a threshold names it.
    thresholds[`http_req_duration{step:${name}}`] = ['p(95)>=0'];
    thresholds[`http_req_duration{step:${name},endpoint:quote}`] = ['p(95)>=0'];
    thresholds[`http_req_duration{step:${name},endpoint:availability}`] = ['p(95)>=0'];
    thresholds[`http_reqs{step:${name}}`] = ['count>=0'];
    thresholds[`http_req_failed{step:${name}}`] = ['rate>=0'];
}

export const options = {
    scenarios,
    thresholds,
    // A new connection per request, so that the Service of Kubernetes spreads the requests over every replica.
    noConnectionReuse: true,
    summaryTrendStats: ['avg', 'med', 'p(95)', 'p(99)', 'max'],
};

function period() {
    const pickup = new Date();
    pickup.setUTCDate(pickup.getUTCDate() + 5 + Math.floor(Math.random() * 30));
    pickup.setUTCHours(9, 0, 0, 0);
    const back = new Date(pickup.getTime() + (1 + Math.floor(Math.random() * 7)) * 24 * 3600 * 1000);
    const text = date => date.toISOString().replace('.000', '');
    return { pickupAt: text(pickup), returnAt: text(back) };
}

export default function () {
    const rentalPeriod = period();
    if (exec.scenario.iterationInTest % 3 === 2) {
        const response = http.post(`${BASE_URL}/quotes`, JSON.stringify({
            categoryCode: 'ECMR',
            pickupStation: 'OPO',
            returnStation: 'OPO',
            rentalPeriod,
            driverBirthDate: '1988-03-14',
            extras: [{ code: 'GPS', quantity: 1 }],
            coverage: 'MEDIUM',
        }), { headers: { 'Content-Type': 'application/json' }, tags: { endpoint: 'quote' }, timeout: '10s' });
        check(response, { 'quote issued': r => r.status === 201 });
    } else {
        const query = `pickupStation=OPO&returnStation=OPO&from=${rentalPeriod.pickupAt}&to=${rentalPeriod.returnAt}`;
        const response = http.get(`${BASE_URL}/availability?${query}`,
            { tags: { endpoint: 'availability', name: 'availability' }, timeout: '10s' });
        check(response, { 'availability read': r => r.status === 200 });
    }
}

export function handleSummary(data) {
    const value = (metric, field) => (data.metrics[metric] ? data.metrics[metric].values[field] : 0) || 0;
    const steps = RATES.map(rate => {
        const duration = `http_req_duration{step:${rate}}`;
        return {
            rate,
            requests: value(`http_reqs{step:${rate}}`, 'count'),
            throughput: value(`http_reqs{step:${rate}}`, 'count') / STEP_SECONDS,
            failed: value(`http_req_failed{step:${rate}}`, 'rate'),
            // The requests that k6 could not send because MAX_VUS were already waiting for an answer.
            unsent: Math.max(0, rate * STEP_SECONDS - value(`http_reqs{step:${rate}}`, 'count')),
            p50: value(duration, 'med'),
            p95: value(duration, 'p(95)'),
            p99: value(duration, 'p(99)'),
            quoteP95: value(`http_req_duration{step:${rate},endpoint:quote}`, 'p(95)'),
            availabilityP95: value(`http_req_duration{step:${rate},endpoint:availability}`, 'p(95)'),
        };
    });
    return { stdout: `\nRESULT ${JSON.stringify(steps)}\n` };
}
