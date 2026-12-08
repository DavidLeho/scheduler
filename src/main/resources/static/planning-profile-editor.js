for (const form of document.querySelectorAll("[data-profile-form]")) {
    const groups = [...form.querySelectorAll("[data-rule-group]")];
    const reference = form.querySelector("[data-rule-reference]");
    const errors = form.querySelector("[data-profile-errors]");
    const title = errors.querySelector("[data-profile-errors-title]");
    const status = errors.querySelector("[data-profile-errors-status]");
    const list = errors.querySelector("[data-profile-errors-list]");
    const note = errors.querySelector(".profile-save-errors-note");
    const save = form.querySelector('button[type="submit"]');
    let saving = false;

    function syncGroups() {
        for (const group of groups) {
            group.disabled = !group.querySelector("[data-rule-switch]").checked;
        }
        reference.disabled = groups.filter(group =>
            ["WEEKLY_WORK_HOURS", "WEEKLY_REST"].includes(group.dataset.ruleGroup)
        ).every(group => group.disabled);
    }

    function draft() {
        const inactive = [...groups, reference].filter(group => group.disabled);
        let body;
        // FormData skips disabled fieldsets. Include their draft values in this submission only.
        try {
            for (const group of inactive) group.disabled = false;
            body = new URLSearchParams(new FormData(form));
        } finally {
            for (const group of inactive) group.disabled = true;
        }
        body.set("ruleGroupsSubmitted", "true");
        body.set("ruleGroupValuesSubmitted", "true");
        for (const group of inactive) {
            if (group.dataset.ruleGroup) body.append("disabledGroups", group.dataset.ruleGroup);
        }
        for (const field of form.elements) {
            if (field.type === "checkbox" && field.name && field.value === "true" && !field.checked) {
                body.set(field.name, "false");
            }
            if (field.name && field.validity?.badInput) {
                body.set(field.name, "érvénytelen számformátum");
            }
        }
        return body;
    }

    function fieldsNamed(name) {
        return [...form.elements].filter(field => field.name === name && field.type !== "hidden");
    }

    function clearErrors() {
        for (const element of form.querySelectorAll("[data-profile-invalid]")) {
            element.removeAttribute("data-profile-invalid");
            element.removeAttribute("aria-invalid");
        }
        errors.hidden = true;
        list.replaceChildren();
    }

    function userValue(value, fields) {
        for (const field of fields) {
            if (field.tagName === "SELECT") {
                const option = [...field.options].find(option => option.value === value);
                if (option) return option.textContent.trim();
            }
            if (field.type === "checkbox" && field.value === value) {
                return field.labels[0]?.textContent.trim() || value;
            }
        }
        return value || "Üres";
    }

    function userLabel(field, control) {
        if (!control || !field.name.includes("[")) return field.label;
        const label = control.getAttribute("aria-label");
        if (label) return label;
        const fieldset = control.closest("fieldset");
        const skill = fieldset?.matches("[data-rule-group]") ? null : fieldset?.querySelector(":scope > legend");
        return skill ? `${skill.textContent.trim()} – ${field.label}` : field.label;
    }

    function renderProblems(problems, failure) {
        clearErrors();
        errors.hidden = false;
        note.textContent = problems.length
            ? "A megadott adatok megmaradtak. Javítsd a jelzett hibákat, majd próbáld újra a mentést."
            : "A megadott adatok megmaradtak. Próbáld újra a mentést.";
        status.textContent = failure || `${problems.length} konfigurációs hiba található.`;
        for (const problem of problems) {
            const item = document.createElement("li");
            const heading = document.createElement("strong");
            heading.textContent = [...new Set(problem.fields.map(field => field.group))].join(" és ");
            item.append(heading);
            const reason = document.createElement("p");
            reason.textContent = problem.reason;
            item.append(reason);
            const details = document.createElement("dl");

            for (const field of problem.fields) {
                const controls = fieldsNamed(field.name);
                for (const control of controls) {
                    const section = control.closest("[data-rule-group], [data-rule-reference], fieldset");
                    const group = section?.closest("[data-rule-group]") || section;
                    if (group) group.dataset.profileInvalid = "";
                    control.dataset.profileInvalid = "";
                    control.setAttribute("aria-invalid", "true");
                }

                const label = document.createElement("dt");
                const target = controls.find(control => !control.disabled);
                const labelText = userLabel(field, target);
                if (target) {
                    const jump = document.createElement("button");
                    jump.type = "button";
                    jump.textContent = labelText;
                    jump.addEventListener("click", () => target.focus());
                    label.append(jump);
                } else {
                    label.textContent = labelText;
                }
                const value = document.createElement("dd");
                value.textContent = field.values.map(value => userValue(value, controls)).join(", ") || "Üres";
                details.append(label, value);
            }
            item.append(details);
            list.append(item);
        }
        title.focus();
    }

    form.addEventListener("change", event => {
        if (event.target.matches("[data-rule-switch]")) syncGroups();
    });
    form.addEventListener("reset", () => {
        clearErrors();
        // The reset event runs before inputs return to their saved defaults.
        queueMicrotask(syncGroups);
    });
    form.addEventListener("submit", async event => {
        event.preventDefault();
        if (saving) return;
        const body = draft();
        saving = true;
        save.disabled = true;
        form.inert = true;
        form.setAttribute("aria-busy", "true");
        clearErrors();
        try {
            const response = await fetch(form.action, {
                method: "POST",
                headers: { Accept: "application/json" },
                body,
            });
            const result = await response.json();
            if (response.ok && result.redirect) {
                window.location.assign(result.redirect);
                return;
            }
            form.inert = false;
            if (response.status === 400 && result.errors?.length) {
                renderProblems(result.errors);
            } else {
                renderProblems([], "A szerver nem tudta menteni a profilt.");
            }
        } catch {
            form.inert = false;
            renderProblems([], "A mentés eredménye nem ellenőrizhető. Ellenőrizd a kapcsolatot.");
        } finally {
            form.inert = false;
            save.disabled = false;
            form.removeAttribute("aria-busy");
            saving = false;
        }
    });
    syncGroups();
}
