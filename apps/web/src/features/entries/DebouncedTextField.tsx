import { useEffect, useRef, useState } from 'react';
import { TextField, type TextFieldProps } from '../../components/ui/TextField';

/**
 * A text filter that commits (trimmed) after the user pauses typing, so each keystroke doesn't
 * refetch the list, or when it loses focus. Follows `value` when it changes from outside, e.g. "Clear filters".
 */
export function DebouncedTextField({
  value,
  onCommit,
  normalize = (text) => text,
  ...props
}: Omit<TextFieldProps, 'value' | 'onChange'> & {
  value: string;
  onCommit: (value: string) => void;
  normalize?: (text: string) => string;
}) {
  const [text, setText] = useState(value);
  const [committed, setCommitted] = useState(value);
  if (value !== committed) {
    setCommitted(value);
    setText(value);
  }
  const onCommitRef = useRef(onCommit);
  useEffect(() => {
    onCommitRef.current = onCommit;
  });

  useEffect(() => {
    const next = text.trim();
    if (next === committed) return;
    const timer = setTimeout(() => onCommitRef.current(next), 300);
    return () => clearTimeout(timer);
  }, [text, committed]);

  return (
    <TextField
      type="search"
      value={text}
      onChange={(e) => setText(normalize(e.target.value))}
      {...props}
      onBlur={(e) => {
        // Commit right away when leaving the field, e.g. to tap "Show results" in the filter sheet.
        const next = text.trim();
        if (next !== committed) onCommitRef.current(next);
        props.onBlur?.(e);
      }}
    />
  );
}
