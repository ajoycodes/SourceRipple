import type { ReactNode } from 'react';

import { features } from '@/app/features';

interface Step {
  title: string;
  text: string;
  art: ReactNode;
}

const STEPS: Step[] = [
  {
    title: 'Watch a page',
    text: 'Add a URL. We fetch it safely, on your schedule, and keep every version.',
    art: (
      <div className="snip">
        <div className="field">
          <span>pay.vendor.dev/docs/payments</span>
          <span className="chip">every 6 h</span>
        </div>
        <p className="meta">
          <i className="ok" />
          checked 2m ago · 200 · 142 ms
        </p>
      </div>
    ),
  },
  {
    title: 'Compare by section',
    text: 'Pages are split into sections, so a footer edit never reads as an API change.',
    art: (
      <ul className="snip sections">
        <li>overview</li>
        <li>authentication</li>
        <li className="is-changed">
          parameters <span>changed</span>
        </li>
        <li>errors</li>
        <li className="is-ignored">
          footer <span>ignored</span>
        </li>
      </ul>
    ),
  },
  {
    title: 'Map dependencies',
    text: 'Say once which services depend on which sections of a page.',
    art: (
      <ul className="snip map">
        <li>
          payment-service <span>payments/parameters</span>
        </li>
        <li>
          checkout-module <span>payments/parameters</span>
        </li>
        <li>
          api-throttle <span>rate-limits</span>
        </li>
      </ul>
    ),
  },
  {
    title: 'Tell the right team',
    text: features.mcpOnLandingPage
      ? 'Impacts reach your inbox, your webhooks and your agents.'
      : features.inAppNotifications
        ? 'Impacts reach your inbox, your notifications and your webhooks.'
        : 'Impacts reach your inbox and your signed webhooks.',
    art: (
      <ul className="snip deliver">
        <li>
          Inbox <span>2 new impacts</span>
        </li>
        <li>
          Webhook <span>impact.detected · 200</span>
        </li>
        {features.mcpOnLandingPage ? (
          <li>
            MCP <span>3 read tools</span>
          </li>
        ) : features.inAppNotifications ? (
          <li>
            Bell <span>1 notification</span>
          </li>
        ) : (
          <li>
            Retries <span>1m · 5m · 30m</span>
          </li>
        )}
      </ul>
    ),
  },
];

export function HowItWorksSection() {
  return (
    <section className="steps" id="how">
      <div className="m-wrap">
        <div className="split-head">
          <h2 className="m-h2">
            How it works
            <br />
            <span className="muted">From a vendor edit to the team that needs to know.</span>
          </h2>
          <p className="m-lead">
            SourceRipple keeps a copy of every page you depend on. When one changes, it finds the
            exact section, looks up who relies on it and tells only them.
          </p>
        </div>
        <ol className="step-grid">
          {STEPS.map((step, index) => (
            <li key={step.title}>
              <div aria-hidden="true">{step.art}</div>
              <h3 className="m-h3">
                <span className="subtle">{index + 1}</span>
                {step.title}
              </h3>
              <p>{step.text}</p>
            </li>
          ))}
        </ol>
      </div>
    </section>
  );
}
