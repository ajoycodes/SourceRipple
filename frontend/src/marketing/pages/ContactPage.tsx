import { Mail } from 'lucide-react';

import { CopyButton } from '@/components/shared/data/CopyButton';
import { GitHubIcon } from '@/marketing/components/GitHubStars';
import { LegalToc } from '@/marketing/components/legal/LegalToc';
import { TEAM } from '@/marketing/components/legal/team';
import { PageMeta } from '@/marketing/components/PageMeta';

const CONTACT_EMAIL = 'khalidahammeduzzal@gmail.com';

const SECTIONS = [
  { id: 'email', label: 'Email' },
  { id: 'team', label: 'Team' },
];

export function ContactPage() {
  return (
    <div className="m-wrap legal">
      <PageMeta
        title="Contact · SourceRipple"
        description="How to reach the people who build SourceRipple."
        path="/contact"
      />
      <LegalToc path="/contact" sections={SECTIONS} />

      <article className="doc">
        <h1>Contact</h1>

        <h2 id="email">Email</h2>
        <p>
          Questions about the project, a request to delete your account, or anything else: email the
          team and we will get back to you.
        </p>
        <div className="contact-mail">
          <Mail aria-hidden="true" />
          <a href={`mailto:${CONTACT_EMAIL}`} className="mono">
            {CONTACT_EMAIL}
          </a>
          <CopyButton value={CONTACT_EMAIL} />
        </div>

        <h2 id="team">Team</h2>
        <p>Three of us build SourceRipple. Find each of us on GitHub.</p>
        <ul className="team-grid">
          {TEAM.map((member) => (
            <li key={member.github}>
              <span className="team-avatar" aria-hidden="true">
                {member.name
                  .split(' ')
                  .map((part) => part[0])
                  .join('')}
              </span>
              <div className="team-name">
                <strong>{member.name}</strong>
                <span>{member.role}</span>
              </div>
              <p>{member.focus}</p>
              <a href={`https://github.com/${member.github}`} target="_blank" rel="noreferrer">
                <GitHubIcon />
                <span className="mono">{member.github}</span>
              </a>
            </li>
          ))}
        </ul>
      </article>
    </div>
  );
}
