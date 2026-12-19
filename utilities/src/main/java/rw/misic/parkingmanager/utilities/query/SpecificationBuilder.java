package rw.misic.parkingmanager.utilities.query;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.From;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import rw.misic.parkingmanager.utilities.exception.ApplicationException;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class SpecificationBuilder {

    private SpecificationBuilder() {
    }

    public static <T> Specification<T> build(FilterRequest request) {
        if (request == null || request.getFilters() == null || request.getFilters().isEmpty()) {
            return (root, query, cb) -> cb.conjunction();
        }
        return (root, query, cb) -> {
            Map<String, Join<?, ?>> joinCache = new HashMap<>();
            List<Predicate> predicates = new ArrayList<>();
            for (FilterCriterion c : request.getFilters()) {
                Predicate p = toPredicate(c, root, cb, joinCache);
                if (p != null) {
                    predicates.add(p);
                }
            }
            if (predicates.isEmpty()) {
                return cb.conjunction();
            }
            return request.isOrMode()
                    ? cb.or(predicates.toArray(new Predicate[0]))
                    : cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    public static Pageable toPageable(FilterRequest request) {
        int page = Math.max(request.getPage(), 0);
        int size = request.getSize() <= 0 ? 20 : request.getSize();
        if (request.getSort() == null || request.getSort().isEmpty()) {
            return PageRequest.of(page, size);
        }
        List<Sort.Order> orders = new ArrayList<>();
        for (SortCriterion s : request.getSort()) {
            Sort.Direction dir = s.getDirection() == SortCriterion.Direction.DESC
                    ? Sort.Direction.DESC
                    : Sort.Direction.ASC;
            orders.add(new Sort.Order(dir, s.getField()));
        }
        return PageRequest.of(page, size, Sort.by(orders));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Predicate toPredicate(
            FilterCriterion c,
            Root<?> root,
            CriteriaBuilder cb,
            Map<String, Join<?, ?>> joinCache
    ) {
        FilterOperator op = c.getOperator();
        if (op == FilterOperator.JSON_EQ || op == FilterOperator.JSON_NEQ
                || op == FilterOperator.JSON_LIKE || op == FilterOperator.JSON_CONTAINS) {
            return jsonPredicate(c, root, cb);
        }

        Path<?> path = resolvePath(root, c.getField(), joinCache);
        Object value = c.getValue();

        return switch (op) {
            case EQ -> cb.equal(path, value);
            case NEQ -> cb.notEqual(path, value);
            case GT -> cb.greaterThan((Expression<Comparable>) path, (Comparable) value);
            case GTE -> cb.greaterThanOrEqualTo((Expression<Comparable>) path, (Comparable) value);
            case LT -> cb.lessThan((Expression<Comparable>) path, (Comparable) value);
            case LTE -> cb.lessThanOrEqualTo((Expression<Comparable>) path, (Comparable) value);
            case LIKE -> likePredicate(cb, (Path<String>) path, String.valueOf(value), c.isCaseSensitive(), false);
            case NOT_LIKE -> likePredicate(cb, (Path<String>) path, String.valueOf(value), c.isCaseSensitive(), true);
            case STARTS_WITH ->
                    likePredicate(cb, (Path<String>) path, value + "%", c.isCaseSensitive(), false);
            case ENDS_WITH ->
                    likePredicate(cb, (Path<String>) path, "%" + value, c.isCaseSensitive(), false);
            case CONTAINS ->
                    likePredicate(cb, (Path<String>) path, "%" + value + "%", c.isCaseSensitive(), false);
            case IN -> path.in(asCollection(value));
            case NOT_IN -> cb.not(path.in(asCollection(value)));
            case IS_NULL -> cb.isNull(path);
            case IS_NOT_NULL -> cb.isNotNull(path);
            case BETWEEN -> betweenPredicate(cb, (Expression<Comparable>) path, value);
            default -> throw new IllegalStateException("unhandled operator " + op);
        };
    }

    private static Predicate jsonPredicate(FilterCriterion c, Root<?> root, CriteriaBuilder cb) {
        String field = c.getField();
        int dot = field.indexOf('.');
        if (dot < 0 || dot == field.length() - 1) {
            throw ApplicationException.badRequest("FILTER_JSON_FIELD_INVALID",
                    "JSON_* operators require field 'column.jsonPath', got: " + field);
        }
        String column = field.substring(0, dot);
        String jsonPath = "$." + field.substring(dot + 1);

        Expression<String> extracted = cb.function(
                "JSON_VALUE",
                String.class,
                root.get(column),
                cb.literal(jsonPath)
        );

        String valueStr = c.getValue() == null ? null : String.valueOf(c.getValue());
        return switch (c.getOperator()) {
            case JSON_EQ -> cb.equal(extracted, valueStr);
            case JSON_NEQ -> cb.notEqual(extracted, valueStr);
            case JSON_LIKE -> jsonLike(cb, extracted, valueStr, c.isCaseSensitive(), false);
            case JSON_CONTAINS -> jsonLike(cb, extracted, "%" + valueStr + "%", c.isCaseSensitive(), false);
            default -> throw new IllegalStateException("not a JSON operator: " + c.getOperator());
        };
    }

    private static Predicate jsonLike(CriteriaBuilder cb, Expression<String> extracted,
                                      String pattern, boolean caseSensitive, boolean negate) {
        Predicate p = caseSensitive
                ? cb.like(extracted, pattern)
                : cb.like(cb.lower(extracted), pattern.toLowerCase());
        return negate ? cb.not(p) : p;
    }

    private static Predicate likePredicate(
            CriteriaBuilder cb,
            Path<String> path,
            String pattern,
            boolean caseSensitive,
            boolean negate
    ) {
        Predicate p = caseSensitive
                ? cb.like(path, pattern)
                : cb.like(cb.lower(path), pattern.toLowerCase());
        return negate ? cb.not(p) : p;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Predicate betweenPredicate(CriteriaBuilder cb, Expression<Comparable> path, Object value) {
        Collection<?> range = asCollection(value);
        if (range.size() != 2) {
            throw ApplicationException.badRequest("FILTER_BETWEEN_INVALID",
                    "BETWEEN expects a 2-element list, got " + range.size());
        }
        Object[] bounds = range.toArray();
        return cb.between(path, (Comparable) bounds[0], (Comparable) bounds[1]);
    }

    private static Collection<?> asCollection(Object value) {
        if (value instanceof Collection<?> c) return c;
        if (value instanceof Object[] a) return List.of(a);
        throw ApplicationException.badRequest("FILTER_COLLECTION_INVALID",
                "Expected a collection or array for IN/NOT_IN/BETWEEN, got " + value);
    }

    private static Path<?> resolvePath(Root<?> root, String fieldPath, Map<String, Join<?, ?>> joinCache) {
        if (fieldPath == null || fieldPath.isBlank()) {
            throw ApplicationException.badRequest("FILTER_FIELD_REQUIRED",
                    "every filter criterion must set a non-blank 'field'");
        }
        String[] parts = fieldPath.split("\\.");
        if (parts.length == 1) {
            return root.get(parts[0]);
        }
        From<?, ?> cursor = root;
        StringBuilder key = new StringBuilder();
        for (int i = 0; i < parts.length - 1; i++) {
            if (!key.isEmpty()) key.append('.');
            key.append(parts[i]);
            String joinKey = key.toString();
            Join<?, ?> join = joinCache.get(joinKey);
            if (join == null) {
                join = cursor.join(parts[i], JoinType.LEFT);
                joinCache.put(joinKey, join);
            }
            cursor = join;
        }
        return cursor.get(parts[parts.length - 1]);
    }
}
