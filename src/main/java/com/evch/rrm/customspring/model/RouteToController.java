package com.evch.rrm.customspring.model;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.lang.reflect.Method;
import java.lang.reflect.Type;
import java.util.List;
import java.util.regex.Pattern;

@Data
@AllArgsConstructor
public class RouteToController {
    private Object bean;
    private Method method;
    private Pattern pathParametersPattern;
    private Type[] type;
    private boolean isStaticRoute;
    private List<AnnotationType> parametersSchema;
}
