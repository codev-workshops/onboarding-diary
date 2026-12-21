import { SelectField } from '../../components/ui/SelectField';
import { useAllRecruits } from './use-all-recruits';

/** Every recruit in the caller's scope; `emptyOption` is the "no recruit chosen" choice. */
export function RecruitSelect({
  value,
  onChange,
  emptyOption,
  error,
}: {
  value: string;
  onChange: (id: string) => void;
  emptyOption: string;
  error?: string;
}) {
  const recruits = useAllRecruits();
  const options = (recruits.data ?? []).map((r) => ({
    value: r.id,
    label: r.isActive ? r.name : `${r.name} (inactive)`,
  }));
  // A saved recruit who has left scope (e.g. reassigned) stays selected, so it can be cleared.
  if (value && recruits.isSuccess && !options.some((o) => o.value === value)) {
    options.push({ value, label: 'Recruit not found' });
  }
  return (
    <SelectField
      label="Recruit"
      emptyOption={emptyOption}
      options={options}
      value={value}
      error={error}
      disabled={recruits.isPending}
      onChange={(e) => onChange(e.target.value)}
    />
  );
}
