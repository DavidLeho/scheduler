{
    const open = document.getElementById("schedulePlanningButton");
    const dialog = document.getElementById("schedulePlanningDialog");
    const status = document.getElementById("schedulePlanningStatus");
    const list = document.getElementById("schedulePlanningList");
    const rows = document.getElementById("schedulePlanningRows");
    const apply = document.getElementById("schedulePlanningApply");
    const discard = document.getElementById("schedulePlanningDiscard");
    const options = document.getElementById("schedulePlanningOptions");
    const team = document.getElementById("schedulePlanningTeam");
    const profile = document.getElementById("schedulePlanningProfile");
    const generate = document.getElementById("schedulePlanningGenerate");
    const profileOptions = Array.from(profile.querySelectorAll("option[data-team]"));
    const profilePlaceholder = profile.options[0];

    let preview;
    let pending;
    let saving = false;

    function clearPreview() {
        pending?.abort();
        preview = null;
        rows.replaceChildren();
        list.hidden = true;
        apply.disabled = true;
        status.textContent = "";
    }

    function updateControls() {
        const profileRequired = team.value !== "demo";
        profile.disabled = saving || !team.value || !profileRequired;
        generate.disabled = saving || !team.value || (profileRequired && !profile.value);
        team.disabled = saving;
        discard.disabled = saving;
    }

    function selectTeam() {
        // Detach other teams' options so keyboard navigation stays within the selected team.
        profile.replaceChildren(profilePlaceholder, ...profileOptions.filter(option => option.dataset.team === team.value));
        for (const option of profile.options) option.hidden = false;
        profile.value = "";
        clearPreview();
        updateControls();
    }

    team.addEventListener("change", selectTeam);
    profile.addEventListener("change", () => {
        clearPreview();
        updateControls();
    });
    open.addEventListener("click", () => {
        selectTeam();
        dialog.showModal();
    });

    options.addEventListener("submit", async event => {
        event.preventDefault();
        if (generate.disabled) return;
        clearPreview();
        const request = new AbortController();
        pending = request;
        const { year, month } = open.dataset;
        const params = new URLSearchParams({ year, month });
        const demo = team.value === "demo";
        if (!demo) {
            params.set("teamId", team.value);
            params.set("profileId", profile.value);
        }
        status.textContent = "Előnézet készítése…";
        try {
            const response = await fetch(`/schedule-planning/${demo ? "preview" : "team-preview"}?${params}`,
                { signal: request.signal, cache: "no-store" });
            if (!response.ok) throw new Error("Preview request failed");
            const result = await response.json();
            if (request.signal.aborted) return;
            if (result.status === "INFEASIBLE") {
                const summary = `${result.unchanged} meglévő beosztás. A kötelező szabályok és a meglévő beosztások alapján nincs megoldás.`;
                status.textContent = result.message ? `${summary} ${result.message}` : summary;
                return;
            }
            if (result.message) {
                status.textContent = result.message;
                return;
            }
            if (result.status && !["OPTIMAL", "FEASIBLE"].includes(result.status)) {
                status.textContent = "A tervező nem adott menthető javaslatot a rendelkezésre álló időben.";
                return;
            }

            status.textContent = demo
                ? `${result.suggestions.length} új beosztás, ${result.skippedDays} nap javaslat nélkül.`
                : `${result.unchanged} változatlan beosztás, ${result.suggestions.length} új javaslat.`;
            if (!result.suggestions.length) return;
            for (const suggestion of result.suggestions) {
                const row = rows.insertRow();
                row.insertCell().textContent = suggestion.date;
                row.insertCell().textContent = suggestion.employeeName;
                row.insertCell().textContent = `${suggestion.shiftCode} (${formatHours(suggestion.hours)} óra)`;
                row.insertCell().textContent = suggestion.assignmentLayer === "STANDBY" ? "Készenlét" : "Normál";
            }
            preview = { demo, body: demo ? result : { token: result.token } };
            list.hidden = false;
            apply.disabled = false;
        } catch (error) {
            if (!request.signal.aborted) status.textContent = "Nem sikerült elkészíteni az előnézetet.";
        }
    });

    dialog.addEventListener("close", clearPreview);
    dialog.addEventListener("cancel", event => {
        if (saving) event.preventDefault();
    });

    apply.addEventListener("click", async () => {
        if (!preview || saving) return;
        saving = true;
        apply.disabled = true;
        updateControls();
        status.textContent = "Beosztás mentése…";
        const selected = preview;
        try {
            const response = await fetch(selected.demo ? "/schedule-planning/apply" : "/schedule-planning/team-apply", {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify(selected.body)
            });
            if (response.status === 409) {
                clearPreview();
                status.textContent = "Az előnézet már nem aktuális. Készíts új előnézetet a mentéshez.";
            } else if (response.ok) {
                window.location.reload();
            } else {
                throw new Error("Apply request failed");
            }
        } catch (error) {
            clearPreview();
            status.textContent = "Nem sikerült megerősíteni a mentést. Ellenőrizd a naptárat, majd készíts új előnézetet.";
        } finally {
            saving = false;
            updateControls();
        }
    });
}
