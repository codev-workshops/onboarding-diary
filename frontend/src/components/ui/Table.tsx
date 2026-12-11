import type { ReactNode } from "react";

export type TableColumn<T> = {
  key: string;
  header: ReactNode;
  cell: (row: T) => ReactNode;
  className?: string;
};

export type TableProps<T> = {
  columns: TableColumn<T>[];
  rows: T[];
  rowKey: (row: T) => string | number;
  /** data-testid per row; defaults to `row-<key>`. */
  rowTestId?: (row: T) => string;
  caption?: string;
  "data-testid"?: string;
};

export function Table<T>({ columns, rows, rowKey, rowTestId, caption, "data-testid": testId }: TableProps<T>) {
  return (
    <div className="rounded-card border-border bg-surface overflow-x-auto border" data-testid={testId}>
      <table className="w-full text-left text-sm">
        {caption ? <caption className="sr-only">{caption}</caption> : null}
        <thead className="bg-neutral-soft text-muted">
          <tr>
            {columns.map((column) => (
              <th key={column.key} scope="col" className={`px-4 py-3 font-semibold ${column.className ?? ""}`}>
                {column.header}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {rows.map((row) => {
            const key = rowKey(row);
            return (
              <tr key={key} className="border-border border-t" data-testid={rowTestId ? rowTestId(row) : `row-${key}`}>
                {columns.map((column) => (
                  <td key={column.key} className={`px-4 py-3 ${column.className ?? ""}`}>
                    {column.cell(row)}
                  </td>
                ))}
              </tr>
            );
          })}
        </tbody>
      </table>
    </div>
  );
}
