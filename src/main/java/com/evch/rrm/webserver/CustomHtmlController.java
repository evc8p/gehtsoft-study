package com.evch.rrm.webserver;

import com.evch.rrm.customspring.Helper;
import com.evch.rrm.customspring.annotation.*;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;

import java.io.File;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static com.evch.rrm.customspring.contract.ServerResponse.DataType.*;

@CustomRequestMapping()
public class CustomHtmlController extends CustomController {
    @StaticRoute
    @CustomGetMapping({"/", "/images"})
    public Response getStartPageOrStatic(Request request) {
        Properties properties = CustomWebServerProperties.get();
        String staticResourcesFolder = properties.getProperty("static_resources_folder");
        staticResourcesFolder = staticResourcesFolder != null ? staticResourcesFolder : "static";
        String path = request.getPath();
        Path root = Paths.get(staticResourcesFolder).toAbsolutePath().normalize();
        String relative = path.startsWith("/") ? path.substring(1) : path;
        Path pathFile = root.resolve(relative).normalize();
        if (!pathFile.startsWith(root)) {
            return new Response(ERROR, "400");
        }

        if (path.equals("/favicon.ico")) {
            String file = staticResourcesFolder + request.getPath();
            if (new File(file).exists()) {
                return new Response(FILE, file);
            }
        }
        if (path.equals("/") || path.equals("/index.html")) {
            String file = staticResourcesFolder + "/index.html";
            if (new File(file).exists()) {
                return new Response(FILE, file);
            }
        }
        String filePath = staticResourcesFolder + request.getPath();
        if (new File(filePath).exists()) {
            return new Response(FILE, filePath);
        }
        return new Response(ERROR, "404");
    }

    @CustomGetMapping("/api/time")
    public Response getTime() {
        String response = """
                {
                    "currentServerTime": "%s"
                }""";
        return new Response(JSON, String.format(response, LocalDateTime.now()));
    }

    @CustomGetMapping("/api/stats")
    public Response getStats() {
        return new Response(JSON, """
                {
                    "stats": "Server has no stats"
                }""");
    }

    @CustomPostMapping("/api/echo")
    public Response sendEcho(Request request) throws JsonProcessingException {
        Map<String, Object> in = Helper.mapper().readValue(request.getBody(), new TypeReference<>() {});
        Map<String, Object> out = Map.of("echoOutput", "Server saw your message: " + in.get("message"));
        return new Response(JSON, Helper.mapper().writeValueAsString(out));
    }

    @CustomGetMapping("/query")
    public Response getTwoQueryParameters(@CustomQueryParameter() Map<String, List<String>> p1, @CustomQueryParameter("test2") List<String> p2, @CustomQueryParameter("test3") String p3) throws JsonProcessingException {
        return new Response(TEXT, "p1 = " + (p1 == null ? "not present" : p1) + ", p2 = " + (p2 == null ? "not present" : p2) + ", p3 = " + (p3 == null ? "not present" : p3));
    }
}
