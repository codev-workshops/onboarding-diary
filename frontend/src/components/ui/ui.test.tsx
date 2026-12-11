import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { useState } from "react";
import { describe, expect, it, vi } from "vitest";
import {
  Alert,
  Badge,
  Button,
  Card,
  EmptyState,
  Input,
  Modal,
  PageHeader,
  Pagination,
  Select,
  Spinner,
  Table,
  Tabs,
  Textarea,
  type TableColumn,
} from "./index";

describe("shared UI components", () => {
  it("Button defaults to type=button and handles clicks", async () => {
    const onClick = vi.fn();
    render(<Button onClick={onClick}>Save</Button>);

    const button = screen.getByRole("button", { name: "Save" });
    expect(button).toHaveAttribute("type", "button");
    await userEvent.click(button);
    expect(onClick).toHaveBeenCalledOnce();
  });

  it("Button applies the requested variant", () => {
    render(<Button variant="secondary">Cancel</Button>);
    expect(screen.getByRole("button", { name: "Cancel" })).toHaveClass("bg-surface");
  });

  it("Badge applies tone classes", () => {
    render(<Badge tone="success">UP</Badge>);
    expect(screen.getByText("UP")).toHaveClass("text-success");
  });

  it("Card and PageHeader render their content", () => {
    render(
      <Card data-testid="card">
        <PageHeader title="Title" description="Description" />
      </Card>,
    );
    expect(screen.getByTestId("card")).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Title" })).toBeInTheDocument();
    expect(screen.getByText("Description")).toBeInTheDocument();
  });
});

describe("form and feedback components", () => {
  it("Input, Textarea and Select wire labels, hints and errors", () => {
    render(
      <>
        <Input label="Email" hint="Work email" error="Required" data-testid="email" />
        <Textarea label="Notes" data-testid="notes" />
        <Select
          label="Status"
          placeholder="All"
          options={[{ value: "OPEN", label: "Open" }]}
          data-testid="status"
          defaultValue=""
        />
      </>,
    );
    const email = screen.getByLabelText("Email");
    expect(email).toHaveAttribute("aria-invalid", "true");
    expect(email).toHaveAccessibleDescription("Work email Required");
    expect(screen.getByTestId("email-error")).toHaveTextContent("Required");
    expect(screen.getByLabelText("Notes")).toHaveAttribute("rows", "4");
    expect(screen.getByLabelText("Notes")).not.toHaveAttribute("aria-invalid");
    expect(screen.getByRole("option", { name: "All" })).toHaveValue("");
    expect(screen.getByRole("combobox", { name: "Status" })).toHaveValue("");
  });

  it("Alert uses role=alert for danger and role=status otherwise", () => {
    render(
      <>
        <Alert tone="danger" title="Failed">
          Try again
        </Alert>
        <Alert tone="success">Saved</Alert>
      </>,
    );
    expect(screen.getByRole("alert")).toHaveTextContent("FailedTry again");
    expect(screen.getByRole("status")).toHaveTextContent("Saved");
  });

  it("Spinner, EmptyState and loading Button render accessibly", () => {
    render(
      <>
        <Spinner label="Loading tasks" />
        <EmptyState title="No tasks" description="Add one" action={<Button>Add task</Button>} data-testid="empty" />
        <Button loading>Saving</Button>
      </>,
    );
    expect(screen.getByRole("status")).toHaveTextContent("Loading tasks");
    expect(screen.getByTestId("empty")).toHaveTextContent("No tasks");
    expect(screen.getByRole("button", { name: "Saving" })).toBeDisabled();
    expect(screen.getByRole("button", { name: "Saving" })).toHaveAttribute("aria-busy", "true");
  });

  it("Table renders headers and rows with test ids", () => {
    type Row = { id: number; name: string };
    const columns: TableColumn<Row>[] = [{ key: "name", header: "Name", cell: (row) => row.name }];
    render(<Table columns={columns} rows={[{ id: 7, name: "Ada" }]} rowKey={(row) => row.id} caption="People" />);
    expect(screen.getByRole("columnheader", { name: "Name" })).toBeInTheDocument();
    expect(screen.getByTestId("row-7")).toHaveTextContent("Ada");
    expect(screen.getByRole("table", { name: "People" })).toBeInTheDocument();
  });

  it("Pagination moves between pages and disables the ends", async () => {
    const onPageChange = vi.fn();
    const { rerender } = render(<Pagination page={0} size={20} totalElements={45} onPageChange={onPageChange} />);
    expect(screen.getByTestId("pagination-status")).toHaveTextContent("Page 1 of 3");
    expect(screen.getByTestId("pagination-prev")).toBeDisabled();
    await userEvent.click(screen.getByTestId("pagination-next"));
    expect(onPageChange).toHaveBeenCalledWith(1);

    rerender(<Pagination page={2} size={20} totalElements={45} onPageChange={onPageChange} />);
    expect(screen.getByTestId("pagination-next")).toBeDisabled();
    await userEvent.click(screen.getByTestId("pagination-prev"));
    expect(onPageChange).toHaveBeenLastCalledWith(1);
  });

  it("Modal closes with Escape, the close button and the backdrop", async () => {
    const onClose = vi.fn();
    const { rerender } = render(
      <Modal open={false} title="Delete task?" onClose={onClose}>
        Body
      </Modal>,
    );
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();

    rerender(
      <Modal open title="Delete task?" onClose={onClose} footer={<Button>Confirm</Button>}>
        Body
      </Modal>,
    );
    const dialog = screen.getByRole("dialog", { name: "Delete task?" });
    expect(dialog).toHaveFocus();
    await userEvent.keyboard("{Escape}");
    await userEvent.click(screen.getByTestId("modal-close"));
    await userEvent.click(screen.getByTestId("modal-backdrop"));
    expect(onClose).toHaveBeenCalledTimes(3);
  });

  it("Tabs switch panels by click and arrow keys", async () => {
    function Harness() {
      const [value, setValue] = useState("open");
      return (
        <Tabs
          label="Task filters"
          value={value}
          onChange={setValue}
          tabs={[
            { id: "open", label: "Open", content: "Open tasks" },
            { id: "done", label: "Done", content: "Done tasks" },
          ]}
        />
      );
    }
    render(<Harness />);
    expect(screen.getByRole("tabpanel")).toHaveTextContent("Open tasks");
    await userEvent.click(screen.getByRole("tab", { name: "Done" }));
    expect(screen.getByRole("tab", { name: "Done" })).toHaveAttribute("aria-selected", "true");
    expect(screen.getByRole("tabpanel")).toHaveTextContent("Done tasks");

    await userEvent.keyboard("{ArrowRight}");
    expect(screen.getByRole("tab", { name: "Open" })).toHaveFocus();
    expect(screen.getByRole("tabpanel")).toHaveTextContent("Open tasks");
    await userEvent.keyboard("{ArrowLeft}");
    expect(screen.getByRole("tabpanel")).toHaveTextContent("Done tasks");
    await userEvent.keyboard("{Enter}");
  });
});
