package com.unibook.publisher.e2e.pages;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.FilePayload;

import java.nio.charset.StandardCharsets;

public class ManuscriptFormPage {

    private final Page page;

    public ManuscriptFormPage(Page page) {
        this.page = page;
    }

    public Locator heading() {
        return page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Подати новий рукопис"));
    }

    public Locator titleField() {
        return page.locator("#title");
    }

    public Locator annotationField() {
        return page.locator("#annotation");
    }

    public Locator draftFileField() {
        return page.locator("#draft");
    }

    public Locator submitButton() {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Подати"));
    }

    public Locator genreCheckbox(String genreName) {
        return page.getByLabel(genreName);
    }

    public Locator genreError() {
        return page.getByText("Оберіть хоча б один жанр");
    }

    public ManuscriptFormPage fillTitle(String title) {
        titleField().fill(title);
        return this;
    }

    public ManuscriptFormPage fillAnnotation(String annotation) {
        annotationField().fill(annotation);
        return this;
    }

    public ManuscriptFormPage attachDraft(String fileName, String content) {
        draftFileField().setInputFiles(new FilePayload(fileName, "text/plain", content.getBytes(StandardCharsets.UTF_8)));
        return this;
    }

    public ManuscriptFormPage checkGenre(String genreName) {
        genreCheckbox(genreName).check();
        return this;
    }

    public void submit() {
        submitButton().click();
    }
}
