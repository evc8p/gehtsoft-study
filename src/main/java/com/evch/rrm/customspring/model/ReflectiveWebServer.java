package com.evch.rrm.customspring.model;

import com.evch.rrm.customspring.annotation.WebServer;

import java.lang.reflect.Method;
import java.util.Objects;

public class ReflectiveWebServer implements WebServer {
    private final Object bean;
    private final Method start;
    private final Method stop;

    public ReflectiveWebServer(Object bean, Method start, Method stop) {
        this.bean = bean;
        this.start = start;
        this.stop = stop;
    }

    @Override
    public void start() throws Exception {
        if  (Objects.isNull(bean)) {
            throw new Exception("(start server) Server has not been initialized");
        }
        start.invoke(bean);
    }

    @Override
    public void stop() throws Exception {
        if  (Objects.isNull(bean)) {
            throw new Exception("(stop server) Server has not been initialized");
        }
        stop.invoke(bean);
    }
}
