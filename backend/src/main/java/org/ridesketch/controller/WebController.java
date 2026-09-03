package org.ridesketch.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class WebController {
    @GetMapping({"/map", "/library", "/patterns", "/login", "/register"})
    public String app() {
        return "forward:/index.html";
    }
}
