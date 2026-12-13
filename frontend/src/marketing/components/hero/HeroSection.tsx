import { ArrowRight } from 'lucide-react';
import { Link } from 'react-router';

import { features } from '@/app/features';

import { InboxWindow } from './InboxWindow';

export function HeroSection() {
  return (
    <section className="hero">
      <div className="hero-rays" aria-hidden="true" />
      <div className="m-wrap">
        <h1 className="m-h1">Know which projects a web change touches</h1>
        <div className="hero-row">
          <p className="m-lead">
            SourceRipple watches the vendor pages your products depend on, shows exactly which
            section changed and flags the teams it affects.
          </p>
          <Link to={{ pathname: '/', hash: '#developers' }} className="hero-new">
            <b>New</b>
            {features.mcpOnLandingPage
              ? 'MCP tools for your agents'
              : 'Signed webhooks for your systems'}
            <ArrowRight className="lucide" aria-hidden="true" />
          </Link>
        </div>
        <div className="stage">
          <InboxWindow />
        </div>
      </div>
    </section>
  );
}
