package com.evch.rrm.customspring.model;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class AnnotationType {
    private Class<?> annotationType;
    private String value;
}
