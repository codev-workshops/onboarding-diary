import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { Badge, Button, Card, PageHeader } from "./index";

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
