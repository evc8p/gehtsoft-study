package com.evch.rrm.customspring;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.Map;

public class Helper {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    public static ObjectMapper mapper() {
        return MAPPER;
    }

    static Object convertType(String value, Class<?> targetType) {
        if (targetType == String.class) return value;
        if (targetType == int.class || targetType == Integer.class)
            return Integer.parseInt(value);
        if (targetType == long.class || targetType == Long.class)
            return Long.parseLong(value);
        if (targetType == byte.class || targetType == Byte.class)
            return Byte.parseByte(value);
        if (targetType == short.class || targetType == Short.class)
            return Short.parseShort(value);
        if (targetType == float.class || targetType == Float.class)
            return Float.parseFloat(value);
        if (targetType == double.class || targetType == Double.class)
            return Double.parseDouble(value);
        if (targetType == boolean.class || targetType == Boolean.class)
            return Boolean.parseBoolean(value);
        if (targetType.isEnum())
            return Enum.valueOf((Class<Enum>) targetType, value);
        throw new RuntimeException("Unsupported @CustomValue type: " + targetType);
    }

    static boolean isAcceptedType (Class<?> type) {
        return type.isPrimitive()
                || type == String.class
                || type == Integer.class || type == Long.class || type == Short.class || type == Byte.class
                || type == Double.class || type == Float.class || type == Boolean.class;
    }

    static boolean isAcceptedBodyType(Type type) {
        if (type instanceof ParameterizedType pt) {
            // Allow Map<String, Object> only
            return pt.getRawType() == Map.class
                    && pt.getActualTypeArguments().length == 2
                    && pt.getActualTypeArguments()[0] == String.class
                    && (pt.getActualTypeArguments()[1] == Object.class ||  pt.getActualTypeArguments()[1] == String.class);
        }
        if (type instanceof Class<?> c) {
            if (c == String.class || c == Map.class) {
                return true;
            }
            // DTO: simple class, not primitive/wrapper/array/enum/interface/abstract class
            return !isAcceptedType(c)
                    && !c.isArray()
                    && !c.isInterface()
                    && !c.isEnum()
                    && !Modifier.isAbstract(c.getModifiers());
        }
        return false;
    }

    static Object convertBody(String body, Type type) {
        if (body == null || body.isBlank()) {
            throw new IllegalArgumentException("Request body is required");
        }
        if (type == String.class) {
            return body;
        }
        try {
            return MAPPER.readValue(body, MAPPER.constructType(type));
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Invalid request body: " + e.getOriginalMessage());
        }
    }
}
