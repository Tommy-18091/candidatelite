/** Small display helpers used by the templates (plain functions work as helpers in GJS). */

const APPLICATION_STATUS = {
  APPLIED: 'Applied',
  INTERVIEW_IN_PROGRESS: 'Interview in progress',
  SELECTED: 'Selected',
  REJECTED: 'Rejected',
};

export const APPLICATION_STATUSES = Object.keys(APPLICATION_STATUS);

export function statusLabel(status) {
  return APPLICATION_STATUS[status] ?? status;
}

export function formatDate(iso) {
  if (!iso) return '';
  return new Date(iso).toLocaleDateString(undefined, {
    year: 'numeric',
    month: 'short',
    day: 'numeric',
  });
}

export function eq(a, b) {
  return a === b;
}

export function includes(list, value) {
  return Array.isArray(list) && list.includes(value);
}
