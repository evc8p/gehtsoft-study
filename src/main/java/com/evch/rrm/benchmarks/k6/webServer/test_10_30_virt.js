import http from 'k6/http';
import { check, sleep } from 'k6';

export const options = {
    vus: 10,
    duration: '30s',
    thresholds: {
        http_req_failed: ['rate<0.01'],
        http_req_duration: ['p(95)<200'],
    },
};

const BASE = 'http://localhost:8080';
const HEADERS = { headers: { 'Accept': 'text/plain' } };
const IDS = [1, 2, 3, 4, 5, 6, 7, 8, 9, 10]; // подставь реальные id из БД

export default function () {
    const id = IDS[Math.floor(Math.random() * IDS.length)];

    let res = http.get(`${BASE}/api/v1/users/${id}`, HEADERS);
    check(res, { 'get by id 200': (r) => r.status === 200 });

    res = http.get(`${BASE}/api/v1/users`, HEADERS);
    check(res, {
        'get all 200': (r) => r.status === 200,
        'get all has names': (r) => r.body.includes('John Smith'),
    });

    sleep(0.1);
}
