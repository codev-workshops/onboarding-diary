import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { HighlightText } from "./HighlightText";

describe("HighlightText", () => {
  it("renders plain text without mark elements when highlights are empty", () => {
    render(<HighlightText text="Onboarding checklist" highlights={[]} />);
    expect(screen.getByText("Onboarding checklist")).toBeInTheDocument();
    expect(screen.queryAllByTestId("search-highlight")).toHaveLength(0);
  });

  it("highlights matched spans inside mark elements", () => {
    render(
      <HighlightText
        text="Request VPN certificate for staging VPN"
        highlights={[
          { start: 8, end: 11 },
          { start: 36, end: 39 },
        ]}
      />,
    );
    const marks = screen.getAllByTestId("search-highlight");
    expect(marks).toHaveLength(2);
    expect(marks[0]).toHaveTextContent("VPN");
    expect(marks[0].tagName).toBe("MARK");
    expect(marks[1]).toHaveTextContent("VPN");
  });

  it("merges overlapping spans and clamps out-of-range offsets", () => {
    render(
      <HighlightText
        text="Hello world"
        highlights={[
          { start: 4, end: 99 },
          { start: -5, end: 6 },
        ]}
      />,
    );
    const marks = screen.getAllByTestId("search-highlight");
    expect(marks).toHaveLength(1);
    expect(marks[0]).toHaveTextContent("Hello world");
  });

  it("renders HTML and script payloads safely as plain text without XSS", () => {
    const payload = '<script>alert("xss")</script> <img src=x onerror=alert(1)>';
    const { container } = render(
      <HighlightText
        text={payload}
        highlights={[
          { start: 1, end: 7 },
          { start: 31, end: 34 },
        ]}
      />,
    );

    expect(container.querySelector("script")).toBeNull();
    expect(container.querySelector("img")).toBeNull();
    expect(container).toHaveTextContent(payload);
    const marks = screen.getAllByTestId("search-highlight");
    expect(marks).toHaveLength(2);
    expect(marks[0]).toHaveTextContent("script");
    expect(marks[1]).toHaveTextContent("img");
  });
});
