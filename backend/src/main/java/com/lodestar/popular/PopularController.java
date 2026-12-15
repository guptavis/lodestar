package com.lodestar.popular;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class PopularController {

    private final HackerNewsService service;

    public PopularController(HackerNewsService service) {
        this.service = service;
    }

    @GetMapping("/api/popular")
    public List<PopularItem> popular() {
        return service.popular();
    }
}
