// SourceRipple load test. Setup signs up one maintainer and adds PAGES watches (200 is the production cap on
// active sources), each on its own fixture page. Then three stages ask for checks at 1, 2 and 3 a second, walking
// the watches in order so no page is checked twice inside the one-minute limit on manual checks. A last stage reads
// the dashboard API with 20 users at once, two minutes after the last check stage. The fixture changes every minute, so nearly every check finds a change.
import http from 'k6/http';
import { check } from 'k6';
import exec from 'k6/execution';
import { Counter, Trend } from 'k6/metrics';

const BASE = __ENV.BASE_URL || 'http://localhost:18080';
const FIXTURE = __ENV.FIXTURE_URL || 'http://docs.vendor.test';
const PAGES = Number(__ENV.PAGES || 200);
const STAGE = __ENV.STAGE_DURATION || '2m';
const STAGE_SECONDS = Number.parseInt(STAGE, 10) * (STAGE.endsWith('m') ? 60 : 1);
const PER_PROJECT = 20;
const PER_ORGANIZATION = 100;
const EMAIL = 'maintainer@loadtest.example';
const PASSWORD = 'loadtest-password-not-secret';

const watchCreate = new Trend('watch_create_duration', true);
const checkRequest = new Trend('check_duration', true);
const checksWithChange = new Counter('checks_with_change');
const checksLimited = new Counter('checks_rate_limited');

const RATES = [1, 2, 3];

function checkStage(index) {
  return {
    executor: 'constant-arrival-rate',
    exec: 'checkOne',
    rate: RATES[index],
    timeUnit: '1s',
    duration: STAGE,
    startTime: `${index * STAGE_SECONDS}s`,
    preAllocatedVUs: 20,
    maxVUs: 120,
    gracefulStop: '30s',
    env: { RATE: String(RATES[index]), OFFSET: String(offset(index)) },
  };
}

// Each stage starts where the last one stopped, so the gap between two checks of one page stays over a minute.
function offset(index) {
  return RATES.slice(0, index).reduce((sum, rate) => sum + rate * STAGE_SECONDS, 0);
}

export const options = {
  setupTimeout: '40m',
  scenarios: {
    checks_1_per_s: checkStage(0),
    checks_2_per_s: checkStage(1),
    checks_3_per_s: checkStage(2),
    reads_20_users: {
      executor: 'constant-vus',
      exec: 'browse',
      vus: 20,
      duration: STAGE,
      // Two minutes for the app to finish any checks still queued from the last stage.
      startTime: `${RATES.length * STAGE_SECONDS + 120}s`,
    },
  },
  // These thresholds only make k6 report each stage on its own. None of them fails the run.
  thresholds: Object.fromEntries(
    ['checks_1_per_s', 'checks_2_per_s', 'checks_3_per_s', 'reads_20_users'].flatMap((name) => [
      [`http_req_duration{scenario:${name}}`, ['p(95)>=0']],
      [`http_req_failed{scenario:${name}}`, ['rate>=0']],
      [`checks{scenario:${name}}`, ['rate>=0']],
      [`http_reqs{scenario:${name}}`, ['count>=0']],
      [`check_duration{scenario:${name}}`, ['p(95)>=0']],
      [`checks_with_change{scenario:${name}}`, ['count>=0']],
      [`checks_rate_limited{scenario:${name}}`, ['count>=0']],
      [`dropped_iterations{scenario:${name}}`, ['count>=0']],
    ]),
  ),
  summaryTrendStats: ['avg', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
};

function xsrf() {
  const cookies = http.cookieJar().cookiesForURL(BASE);
  return cookies['XSRF-TOKEN'] ? cookies['XSRF-TOKEN'][0] : '';
}

function send(method, path, body, tags) {
  const params = {
    headers: { 'Content-Type': 'application/json', Accept: 'application/json', 'X-XSRF-TOKEN': xsrf() },
    tags: tags || {},
    timeout: '120s',
  };
  return http.request(method, `${BASE}${path}`, body === undefined ? null : JSON.stringify(body), params);
}

function must(response, what) {
  if (response.status < 200 || response.status >= 300) {
    throw new Error(`${what} failed with ${response.status}: ${response.body}`);
  }
  return response.json();
}

export function setup() {
  http.get(`${BASE}/api/v1/auth/me`);
  const registered = send('POST', '/api/v1/auth/register', {
    email: EMAIL,
    password: PASSWORD,
    displayName: 'Load test',
    accountType: 'MAINTAINER',
  });
  if (registered.status !== 201 && registered.status !== 200 && registered.status !== 409) {
    throw new Error(`register failed with ${registered.status}: ${registered.body}`);
  }
  must(send('POST', '/api/v1/auth/login', { email: EMAIL, password: PASSWORD }), 'login');
  http.get(`${BASE}/api/v1/auth/me`);

  const projects = [];
  const watches = [];
  for (let page = 0; page < PAGES; page++) {
    if (page % PER_ORGANIZATION === 0) {
      projects.organization = must(
        send('POST', '/api/v1/organizations', { name: `Load test ${page / PER_ORGANIZATION + 1}` }),
        'create organization',
      ).id;
    }
    if (page % PER_PROJECT === 0) {
      const project = must(
        send('POST', `/api/v1/organizations/${projects.organization}/projects`, {
          name: `Services ${page / PER_PROJECT + 1}`,
        }),
        'create project',
      );
      projects.push(project.id);
    }

    const name = `page-${String(page + 1).padStart(3, '0')}`;
    const created = send(
      'POST',
      `/api/v1/projects/${projects[projects.length - 1]}/watches`,
      { url: `${FIXTURE}/docs/${name}`, name, mode: 'WHOLE_PAGE', sectionKeys: [], notifyOnChange: false },
      { name: 'create watch' },
    );
    watchCreate.add(created.timings.duration);
    watches.push(must(created, `create watch ${name}`).watchId);
  }

  const cookies = http.cookieJar().cookiesForURL(BASE);
  return {
    projects: [...projects],
    watches,
    cookies: Object.fromEntries(Object.entries(cookies).map(([key, values]) => [key, values[0]])),
  };
}

// k6 empties each user's cookie jar at the start of every iteration, so the session goes back in every time.
function signIn(data) {
  const jar = http.cookieJar();
  for (const [name, value] of Object.entries(data.cookies)) {
    jar.set(BASE, name, value);
  }
}

export function checkOne(data) {
  signIn(data);
  const index = (Number(__ENV.OFFSET) + exec.scenario.iterationInTest) % data.watches.length;
  const response = send('POST', `/api/v1/watches/${data.watches[index]}/check`, undefined, {
    name: 'check now',
  });

  if (response.status === 429) {
    checksLimited.add(1);
    return;
  }
  checkRequest.add(response.timings.duration);
  const outcome = response.status === 200 ? response.json('outcome') : null;
  check(response, {
    'check succeeded': () => ['CHANGED', 'UNCHANGED', 'NOT_MODIFIED'].includes(outcome),
  });
  if (outcome === 'CHANGED') {
    checksWithChange.add(1);
  }
}

export function browse(data) {
  signIn(data);
  const project = data.projects[exec.vu.idInTest % data.projects.length];
  const changes = send('GET', `/api/v1/projects/${project}/changes?page=0&size=20`, undefined, {
    name: 'list changes',
  });
  check(changes, { 'changes listed': (r) => r.status === 200 });

  const items = changes.status === 200 ? changes.json('items') || [] : [];
  if (items.length > 0) {
    const change = items[exec.scenario.iterationInTest % items.length];
    const detail = send('GET', `/api/v1/changes/${change.changeId}`, undefined, {
      name: 'change detail',
    });
    check(detail, { 'change opened': (r) => r.status === 200 });
  }

  const watches = send('GET', `/api/v1/projects/${project}/watches?page=0&size=20`, undefined, {
    name: 'list watches',
  });
  check(watches, { 'watches listed': (r) => r.status === 200 });
}

export function handleSummary(summary) {
  return {
    '/results/summary.json': JSON.stringify(summary, null, 2),
    stdout: `\nk6 finished. Numbers are in results/summary.json, RESULTS.md has the table.\n`,
  };
}
