/** `{ KEY: 'Label' }` → select options, in declaration order. */
export function optionsFrom(labels: Record<string, string>) {
  return Object.entries(labels).map(([value, label]) => ({ value, label }));
}
