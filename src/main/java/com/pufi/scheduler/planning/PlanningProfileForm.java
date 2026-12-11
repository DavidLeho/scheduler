package com.pufi.scheduler.planning;

import jakarta.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.PropertyAccessorFactory;
import org.springframework.core.ResolvableType;
import org.springframework.format.support.DefaultFormattingConversionService;
import org.springframework.validation.BindingResult;
import org.springframework.validation.DataBinder;
import org.springframework.web.bind.ServletRequestDataBinder;

final class PlanningProfileForm {
    private static final DefaultFormattingConversionService CONVERSION = new DefaultFormattingConversionService();

    private final HttpServletRequest request;
    private final Set<PlanningRuleGroup> disabled;
    private final Map<String, String> labels;
    private final List<Problem> problems = new ArrayList<>();
    private final List<String> invalidFields = new ArrayList<>();

    PlanningProfileForm(HttpServletRequest request, Set<PlanningRuleGroup> disabled, Map<String, String> labels) {
        this.request = request;
        this.disabled = disabled;
        this.labels = labels;
    }

    boolean active(PlanningRuleGroup group) {
        return !disabled.contains(group);
    }

    boolean active(String field) {
        var group = PlanningRuleGroup.forField(field);
        if (group != null) return active(group);
        return !field.startsWith("weeklyReference")
                || active(PlanningRuleGroup.WEEKLY_WORK_HOURS) || active(PlanningRuleGroup.WEEKLY_REST);
    }

    PlanningRules bindRules(PlanningRules previous) {
        var binder = new ServletRequestDataBinder(null, "rules");
        binder.setTargetType(ResolvableType.forClass(PlanningRules.class));
        binder.setConversionService(CONVERSION);
        var originalValues = previous == null ? null : PropertyAccessorFactory.forDirectFieldAccess(previous);
        var submitted = ServletRequestDataBinder.valueResolver(request, binder);
        binder.construct(new DataBinder.ValueResolver() {
            @Override
            public Object resolveValue(String name, Class<?> type) {
                if (name.equals("elapsedRestMinutes") && request.getParameter("elapsedRestHours") != null) {
                    return elapsedRestMinutes(previous);
                }
                Object value = submitted.resolveValue(name, type);
                if (value != null && CONVERSION.canConvert(value.getClass(), type)) {
                    try {
                        return CONVERSION.convert(value, type);
                    } catch (IllegalArgumentException | org.springframework.core.convert.ConversionException invalid) {
                        if (active(name)) invalid(name, "Az érték formátuma érvénytelen.");
                    }
                }
                if (active(name)) return null;
                // Keep the prior typed value when an inactive draft cannot be represented.
                if (originalValues != null) return originalValues.getPropertyValue(name);
                return type == PlanningRules.Mode.class ? PlanningRules.Mode.OFF : null;
            }

            @Override
            public Set<String> getNames() {
                return submitted.getNames();
            }
        });
        bindingErrors(binder.getBindingResult());
        return (PlanningRules) binder.getTarget();
    }

    private Integer elapsedRestMinutes(PlanningRules previous) {
        String field = "elapsedRestHours";
        String value = request.getParameter(field);
        if (value.isBlank()) return null;
        try {
            BigDecimal hours = new BigDecimal(value.strip().replace(',', '.'));
            if (active(field) && (hours.signum() < 0 || hours.compareTo(BigDecimal.valueOf(24)) > 0)) {
                invalid(field, "Az érték 0 és 24 óra közé essen.");
                return null;
            }
            BigDecimal minutes = hours.multiply(BigDecimal.valueOf(60));
            if (minutes.abs().compareTo(new BigDecimal("0.5")) < 0) return 0;
            if (minutes.abs().compareTo(BigDecimal.valueOf(1L + Integer.MAX_VALUE)) > 0) {
                throw new ArithmeticException("Rest duration does not fit in whole minutes");
            }
            return minutes.setScale(0, RoundingMode.HALF_UP).intValueExact();
        } catch (NumberFormatException | ArithmeticException invalid) {
            if (active(field)) {
                invalid(field, "Órában adj meg számot, például 11,5.");
                return null;
            }
            return previous == null ? null : previous.elapsedRestMinutes();
        }
    }

    void bindingErrors(BindingResult binding) {
        for (var field : binding.getFieldErrors()) {
            if (active(field.getField())) invalid(field.getField(), "Az érték formátuma érvénytelen.");
        }
    }

    Set<Long> shiftIds(String field, Set<Long> previous, boolean allValuesSubmitted) {
        String[] submitted = request.getParameterValues(field);
        if (submitted == null) return !active(field) && !allValuesSubmitted ? Set.copyOf(previous) : Set.of();
        try {
            var ids = new java.util.LinkedHashSet<Long>();
            for (String value : submitted) ids.add(Long.valueOf(value));
            return ids;
        } catch (NumberFormatException badId) {
            if (active(field)) invalid(field, "Érvénytelen műszaktípus-azonosító.");
            return Set.copyOf(previous);
        }
    }

    Map<Long, Integer> numbers(String prefix, Map<Long, Integer> previous, boolean valuesSubmitted) {
        var result = new LinkedHashMap<Long, Integer>();
        String opening = prefix + "[";
        var fields = request.getParameterMap().keySet().stream().filter(name -> name.startsWith(opening)).sorted().toList();
        if (!valuesSubmitted && fields.isEmpty()) return previous;
        for (String field : fields) {
            Long id = null;
            try {
                if (!field.endsWith("]")) throw new NumberFormatException();
                id = Long.valueOf(field.substring(opening.length(), field.length() - 1));
                String value = request.getParameter(field);
                if (value != null && !value.isBlank()) result.put(id, Integer.valueOf(value.strip()));
            } catch (NumberFormatException invalid) {
                if (active(field)) invalid(field, "A mezőhöz érvényes azonosító és egész szám szükséges.");
                else if (id != null && previous.containsKey(id)) result.put(id, previous.get(id));
            }
        }
        return result;
    }

    void invalid(String field, String reason) {
        problem(reason, field);
        invalidFields.add(field);
    }

    void range(String field, Integer amount, int min, int max) {
        if (active(field) && amount != null && (amount < min || amount > max)) {
            invalid(field, "Az érték " + min + " és " + max + " közötti egész szám legyen.");
        }
    }

    void require(boolean valid, String reason, String... fields) {
        if (!valid && Arrays.stream(fields).allMatch(this::active)
                && Arrays.stream(fields).noneMatch(invalidFields::contains)) {
            problem(reason, fields);
        }
    }

    void problem(String reason, String... fields) {
        List<Field> details = Arrays.stream(fields).distinct().map(this::field).toList();
        problems.add(new Problem(reason, details));
    }

    List<Problem> problems() {
        return List.copyOf(problems);
    }

    private Field field(String name) {
        String label = labels.getOrDefault(name, labels.getOrDefault(name.split("\\[", 2)[0], name));
        var group = PlanningRuleGroup.forField(name);
        String groupLabel = group == null
                ? name.startsWith("weeklyReference") ? "Heti elszámolási időszak" : "Alapadatok" : group.label();
        String[] values = request.getParameterValues(name);
        List<String> submitted = values == null ? List.of() : Arrays.asList(values);
        return new Field(name, label, groupLabel, submitted);
    }

    record Field(String name, String label, String group, List<String> values) {}
    record Problem(String reason, List<Field> fields) {}
}
