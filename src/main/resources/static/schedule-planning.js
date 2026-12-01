const planningButton = document.getElementById("schedulePlanningButton");
const planningDialog = document.getElementById("schedulePlanningDialog");
const planningStatus = document.getElementById("schedulePlanningStatus");
const planningList = document.getElementById("schedulePlanningList");
const planningRows = document.getElementById("schedulePlanningRows");
const planningApply = document.getElementById("schedulePlanningApply");
const planningDiscard = document.getElementById("schedulePlanningDiscard");

let planningPreview;
let previewRequest;
let applyingPlan = false;

planningButton.addEventListener("click", async () => {
    const { year, month } = planningButton.dataset;
    const request = new AbortController();

    previewRequest?.abort();
    previewRequest = request;
    planningPreview = null;
    planningRows.replaceChildren();
    planningList.hidden = true;
    planningApply.disabled = true;
    planningStatus.textContent = "Előnézet készítése…";
    planningDialog.showModal();

    try {
        const params = new URLSearchParams({ year, month });
        const response = await fetch(`/schedule-planning/preview?${params}`, { signal: request.signal, cache: "no-store" });
        if (!response.ok) throw new Error("Preview request failed");
        const preview = await response.json();
        if (request.signal.aborted) return;

        planningPreview = preview;
        if (!preview.suggestions.length) {
            planningStatus.textContent = "Erre a hónapra nincs új beosztási javaslat.";
            return;
        }

        for (const suggestion of preview.suggestions) {
            const row = planningRows.insertRow();
            row.insertCell().textContent = suggestion.date;
            row.insertCell().textContent = suggestion.employeeName;
            row.insertCell().textContent = `${suggestion.shiftCode} (${formatHours(suggestion.hours)} óra)`;
        }
        planningStatus.textContent = `${preview.suggestions.length} új beosztás, ${preview.skippedDays} nap javaslat nélkül.`;
        planningList.hidden = false;
        planningApply.disabled = false;
    } catch (error) {
        if (!request.signal.aborted) planningStatus.textContent = "Nem sikerült elkészíteni az előnézetet.";
    }
});

planningDialog.addEventListener("close", () => previewRequest?.abort());
planningDialog.addEventListener("cancel", event => {
    if (applyingPlan) event.preventDefault();
});

planningApply.addEventListener("click", async () => {
    if (!planningPreview || applyingPlan) return;

    applyingPlan = true;
    planningApply.disabled = true;
    planningDiscard.disabled = true;
    planningStatus.textContent = "Beosztás mentése…";
    try {
        const response = await fetch("/schedule-planning/apply", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify(planningPreview)
        });
        if (response.status === 409) {
            planningPreview = null;
            planningStatus.textContent = "A beosztás vagy a törzsadatok megváltoztak. Vesd el ezt a javaslatot, és készíts új előnézetet.";
        } else if (response.ok) {
            window.location.reload();
        } else {
            throw new Error("Apply request failed");
        }
    } catch (error) {
        planningStatus.textContent = "Nem sikerült megerősíteni a mentést. Ellenőrizd a naptárat, majd készíts új előnézetet.";
        planningPreview = null;
    } finally {
        applyingPlan = false;
        planningDiscard.disabled = false;
    }
});
