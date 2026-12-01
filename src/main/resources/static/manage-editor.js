{
    const buttons = Array.from(document.querySelectorAll("[data-editor-target]"));
    const empty = document.getElementById("manage-workspace-empty");
    let activeButton = null;

    function select(button, focus = false) {
        activeButton = button;
        empty.hidden = Boolean(button);
        for (const candidate of buttons) {
            const selected = candidate === button;
            const editor = document.getElementById(candidate.dataset.editorTarget);
            candidate.setAttribute("aria-pressed", String(selected));
            editor.hidden = !selected;
            if (selected && focus) editor.querySelector("h3").focus();
        }
    }

    for (const button of buttons) {
        button.addEventListener("click", () => select(button, true));
    }
    document.querySelectorAll("[data-editor-cancel]").forEach(button => {
        button.addEventListener("click", () => {
            const previous = activeButton;
            button.form.reset();
            select(null);
            previous?.focus();
        });
    });
    select(buttons.find(button => !button.hasAttribute("data-editor-new")) ?? null);
}
