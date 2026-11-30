package rw.misic.parkingmanager.utilities;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import java.util.List;
import java.util.TreeMap;

public final class UtilSerializer {

    private static final ObjectMapper objectMapper = JsonMapper.builder()
            .disable(SerializationFeature.FAIL_ON_EMPTY_BEANS)
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
            .configure(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES, false)
            .changeDefaultPropertyInclusion(incl -> incl.withValueInclusion(JsonInclude.Include.NON_NULL))
            .disable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS)
            .addMixIn(Throwable.class, NoStackTraceMixin.class)
            .build();

    private UtilSerializer() {
    }

    @JsonIgnoreProperties({"stackTrace", "suppressed", "cause", "localizedMessage"})
    private abstract static class NoStackTraceMixin {
    }

    public static <T> JsonNode toJsonNode(T inputObject) {
        return objectMapper.valueToTree(inputObject);
    }

    public static <T> String toJsonString(T inputObject) {
        try {
            return objectMapper.writeValueAsString(inputObject);
        } catch (JacksonException e) {
            throw new RuntimeException("Error serializing object to JSON", e);
        }
    }

    public static <T> T fromJsonNode(JsonNode jsonNode, Class<T> clazz) {
        try {
            return jsonNode == null ? null : objectMapper.treeToValue(jsonNode, clazz);
        } catch (JacksonException e) {
            throw new RuntimeException("Error deserializing JSON node", e);
        }
    }

    public static <T> T fromJsonNode(JsonNode jsonNode, TypeReference<T> typeReference) {
        try {
            return jsonNode == null ? null : objectMapper.treeToValue(jsonNode, typeReference);
        } catch (JacksonException e) {
            throw new RuntimeException("Error deserializing JSON node", e);
        }
    }

    public static <T> T fromJsonString(String jsonString, Class<T> clazz) {
        try {
            if (jsonString == null || jsonString.isBlank()) return null;
            return objectMapper.readValue(jsonString, clazz);
        } catch (JacksonException e) {
            throw new RuntimeException("Error deserializing JSON string", e);
        }
    }

    public static <T> T fromJsonString(String jsonString, TypeReference<T> typeRef) {
        try {
            if (jsonString == null || jsonString.isBlank()) return null;
            return objectMapper.readValue(jsonString, typeRef);
        } catch (JacksonException e) {
            throw new RuntimeException("Error deserializing JSON string", e);
        }
    }

    public static <T> JsonNode toJsonArray(List<T> inputList) {
        return objectMapper.valueToTree(inputList);
    }

    public static <T> List<T> fromJsonArray(JsonNode jsonNode, Class<T> clazz) {
        if (jsonNode == null) return null;
        try {
            return objectMapper.treeToValue(
                    jsonNode,
                    objectMapper.getTypeFactory().constructCollectionType(List.class, clazz)
            );
        } catch (JacksonException e) {
            throw new RuntimeException("Error deserializing JSON array", e);
        }
    }

    public static boolean isValidJson(String jsonString) {
        if (jsonString == null || jsonString.isBlank()) return false;
        try {
            objectMapper.readTree(jsonString);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static <T> T applyPatch(T target, JsonNode patch) {
        if (target == null || patch == null) return target;
        try {
            return objectMapper.readerForUpdating(target).readValue(patch);
        } catch (Exception e) {
            throw new RuntimeException("Error applying patch", e);
        }
    }

    public static JsonNode sortJson(JsonNode node) {
        if (node.isObject()) {
            ObjectNode sorted = JsonNodeFactory.instance.objectNode();
            TreeMap<String, JsonNode> map = new TreeMap<>();
            node.propertyNames().forEach(field -> map.put(field, sortJson(node.get(field))));
            map.forEach(sorted::set);
            return sorted;
        } else if (node.isArray()) {
            ArrayNode sortedArray = JsonNodeFactory.instance.arrayNode();
            for (JsonNode item : node) {
                sortedArray.add(sortJson(item));
            }
            return sortedArray;
        }
        return node;
    }
}
