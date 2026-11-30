package com.evch.rrm.customspring.contract;

import lombok.Getter;
import lombok.Setter;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public class ServerRequest {
    @Getter @Setter
    private String method;
    @Getter @Setter
    private String uri;
    @Getter @Setter
    private String version;
    @Getter @Setter
    private Map<String, String> headers;
    @Getter @Setter
    private String body;
    @Getter @Setter
    private String path = null;
    private String prefix = null;
    @Getter @Setter
    private String rawQuery = null;
    @Getter @Setter
    private Map<String, List<String>> queryParameters;

    public void reset() {
        method = "";
        uri = "";
        version = "";
        headers = new HashMap<>();
        body = "";
    }

    public String getPath() {
        if (Objects.isNull(this.path)) {
            this.path = this.uri.contains("?") ? this.uri.substring(0, this.uri.indexOf("?")) : this.uri;
        }
        return this.path;
    }

    public String getPrefix() {
        if (Objects.isNull(this.prefix)) {
            this.prefix = getPath().replaceAll("[^/]+\\.[^/]+$", "");
            if (prefix.length() > 1 && prefix.endsWith("/"))
                this.prefix = this.prefix.substring(0, this.prefix.length() - 1);
        }
        return this.prefix;
    }

    public String getRawQuery() {
        if (Objects.isNull(this.rawQuery)) {
            this.rawQuery = this.uri.contains("?") ? this.uri.substring(this.uri.indexOf("?") + 1).trim() : "";
        }
        return this.rawQuery;
    }

    @Override
    public String toString() {
        return "ServerRequest{" +
                "method='" + method + '\'' +
                ", uri='" + uri + '\'' +
                ", version='" + version + '\'' +
                ", headers=" + headers +
                ", body='" + body + '\'' +
                ", path='" + path + '\'' +
                ", prefix='" + prefix + '\'' +
                ", rawQuery='" + rawQuery + '\'' +
                ", queryParameters=" + queryParameters +
                '}';
    }
}
