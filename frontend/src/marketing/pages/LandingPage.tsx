import { features } from '@/app/features';
import { FaqSection } from '@/marketing/components/FaqAccordion';
import { HeroSection } from '@/marketing/components/hero/HeroSection';
import { PageMeta } from '@/marketing/components/PageMeta';
import { CapabilitiesSection } from '@/marketing/components/sections/CapabilitiesSection';
import { CloserSection } from '@/marketing/components/sections/CloserSection';
import { DevelopersSection } from '@/marketing/components/sections/DevelopersSection';
import { HowItWorksSection } from '@/marketing/components/sections/HowItWorksSection';
import { StatementSection } from '@/marketing/components/sections/StatementSection';

export function LandingPage() {
  return (
    <>
      <PageMeta
        title="SourceRipple · Know which projects a web change touches"
        description={`Open-source${features.mcpOnLandingPage ? ', agent-ready' : ''} change intelligence. SourceRipple watches the pages your products depend on, shows exactly what changed and flags the projects that depend on it.`}
        path="/"
      />
      <HeroSection />
      <StatementSection />
      <HowItWorksSection />
      <CapabilitiesSection />
      <DevelopersSection />
      <FaqSection />
      <CloserSection />
    </>
  );
}
