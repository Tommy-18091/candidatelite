/**
 * Which role may open which page (decision D-113). The server enforces the real rules
 * (security.xml); this only keeps people away from pages that would answer 403.
 * ADMIN = HR, RECRUITER = recruiter.
 */
const HR_ONLY = [
  'authenticated.dashboard',
  'authenticated.settings.recruiters',
  'authenticated.settings.teams',
  'authenticated.settings.jobs',
];

export function canOpen(role, routeName) {
  if (!routeName) return true;
  if (HR_ONLY.some((r) => routeName === r || routeName.startsWith(`${r}.`))) {
    return role === 'ADMIN';
  }
  return true;
}

/** Landing page after login. */
export function homeRouteFor(role) {
  return role === 'ADMIN'
    ? 'authenticated.dashboard'
    : 'authenticated.candidates.new';
}
