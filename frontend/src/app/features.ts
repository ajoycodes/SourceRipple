/**
 * Built features that are hidden from the interface. The code and the API behind each one stay in
 * place; set a flag to true to show it again.
 */
const flags = {
  /** Project API keys and the MCP tab on the Integrations page. */
  apiKeysAndMcp: true,
  /** Every mention of MCP on the landing page. */
  mcpOnLandingPage: false,
  /** The "Send test" webhook button. */
  webhookTestPing: false,
  /**
   * The Monitor runs, Failing sources and Stats tabs in the admin console. The backend endpoints are
   * off too unless sourceripple.features.admin-monitoring is true.
   */
  adminMonitoring: false,
  /** The privacy and terms pages and every link to them. */
  legalPages: true,
  /** Creating and switching organizations; a new maintainer gets one workspace automatically. */
  multipleOrganizations: false,
  /** The ⌘K command palette, the search box that opens it and every keyboard shortcut. */
  commandPaletteAndShortcuts: false,
  /** The Graph view of the dependency map; the table stays. */
  dependencyGraph: false,
  /**
   * The notifications page, the sidebar bell and the "Notify on change" option on a new watch. The
   * in-app channel still records notifications.
   */
  inAppNotifications: false,
};

export const features: Readonly<Record<keyof typeof flags, boolean>> = flags;
