import { expect, type Locator, type Page } from "@playwright/test";

export type FeedbackDirectionFilter = "ALL" | "MANAGER_TO_RECRUIT" | "RECRUIT_TO_MANAGER";

export type SubmitFeedbackInput = {
  recipientLabel?: string;
  rating?: 1 | 2 | 3 | 4 | 5;
  body: string;
};

export class FeedbackPage {
  readonly page: Page;
  readonly root: Locator;
  readonly giveFeedbackButton: Locator;
  readonly statusMessage: Locator;
  readonly directionTabs: Locator;
  readonly list: Locator;
  readonly emptyState: Locator;

  readonly giveModal: Locator;
  readonly giveForm: Locator;
  readonly recipientSelect: Locator;
  readonly ratingSelect: Locator;
  readonly bodyInput: Locator;
  readonly submitButton: Locator;
  readonly cancelButton: Locator;

  readonly deleteModal: Locator;
  readonly deleteMessage: Locator;
  readonly deleteConfirmButton: Locator;
  readonly deleteCancelButton: Locator;

  constructor(page: Page) {
    this.page = page;
    this.root = page.getByTestId("feedback-page");
    this.giveFeedbackButton = page.getByTestId("give-feedback-button");
    this.statusMessage = page.getByTestId("feedback-status-message");
    this.directionTabs = page.getByTestId("feedback-direction-tabs");
    this.list = page.getByTestId("feedback-list");
    this.emptyState = page.getByTestId("feedback-empty");

    this.giveModal = page.getByTestId("give-feedback-modal");
    this.giveForm = page.getByTestId("give-feedback-form");
    this.recipientSelect = page.getByTestId("give-feedback-recipient");
    this.ratingSelect = page.getByTestId("give-feedback-rating");
    this.bodyInput = page.getByTestId("give-feedback-body");
    this.submitButton = page.getByTestId("give-feedback-submit");
    this.cancelButton = page.getByTestId("give-feedback-cancel");

    this.deleteModal = page.getByTestId("feedback-delete-modal");
    this.deleteMessage = page.getByTestId("feedback-delete-message");
    this.deleteConfirmButton = page.getByTestId("feedback-delete-confirm");
    this.deleteCancelButton = page.getByTestId("feedback-delete-cancel");
  }

  async goto() {
    await this.page.goto("/feedback");
    await expect(this.root).toBeVisible();
  }

  directionTab(direction: FeedbackDirectionFilter) {
    return this.page.getByTestId(`feedback-direction-tabs-${direction}`);
  }

  async selectDirection(direction: FeedbackDirectionFilter) {
    const tab = this.directionTab(direction);
    await tab.click();
    await expect(tab).toHaveAttribute("aria-selected", "true");
  }

  item(id: number) {
    return this.page.getByTestId(`feedback-item-${id}`);
  }

  itemDirection(id: number) {
    return this.page.getByTestId(`feedback-direction-${id}`);
  }

  itemRating(id: number) {
    return this.page.getByTestId(`feedback-rating-${id}`);
  }

  itemAuthor(id: number) {
    return this.page.getByTestId(`feedback-author-${id}`);
  }

  itemRecipient(id: number) {
    return this.page.getByTestId(`feedback-recipient-${id}`);
  }

  itemBody(id: number) {
    return this.page.getByTestId(`feedback-body-${id}`);
  }

  itemDeleteButton(id: number) {
    return this.page.getByTestId(`feedback-delete-${id}`);
  }

  async openGiveFeedbackModal() {
    await this.giveFeedbackButton.click();
    await expect(this.giveModal).toBeVisible();
    await expect(this.recipientSelect).toBeVisible();
  }

  async submitFeedback({ recipientLabel, rating, body }: SubmitFeedbackInput): Promise<number> {
    await this.openGiveFeedbackModal();

    if (recipientLabel) {
      await this.recipientSelect.selectOption({ label: recipientLabel });
    }
    if (rating !== undefined) {
      await this.ratingSelect.selectOption(String(rating));
    }
    await this.bodyInput.fill(body);

    const createResponsePromise = this.page.waitForResponse(
      (res) => res.url().includes("/api/v1/feedback") && res.request().method() === "POST",
    );
    await this.submitButton.click();
    const createResponse = await createResponsePromise;
    expect(createResponse.status()).toBe(201);
    const created = (await createResponse.json()) as { id: number };

    await expect(this.giveModal).toBeHidden();
    await expect(this.statusMessage).toHaveText("Feedback submitted.");
    return created.id;
  }

  async deleteFeedback(id: number) {
    await this.itemDeleteButton(id).click();
    await expect(this.deleteModal).toBeVisible();
    await this.deleteConfirmButton.click();
    await expect(this.deleteModal).toBeHidden();
    await expect(this.statusMessage).toHaveText("Feedback deleted.");
  }
}
