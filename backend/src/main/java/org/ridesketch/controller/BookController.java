package org.ridesketch.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.ridesketch.common.Result;
import org.ridesketch.domain.*;
import org.ridesketch.dto.BookRequest;
import org.ridesketch.security.LoginPrincipal;
import org.ridesketch.service.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v2/roadbooks")
@RequiredArgsConstructor
public class BookController {
    private final BookPlanner planner;
    private final BookLibrary library;
    private final GpxWriter gpx;

    private final GuideSearch guide;

    @GetMapping("/guide")
    public Result<List<GuideSearch.Passage>> guide(@RequestParam String q) throws java.io.IOException {
        return Result.ok(guide.search(q));
    }

    @GetMapping("/places")
    public Result<List<Place>> places() {
        return Result.ok(planner.places());
    }

    @PostMapping("/plan")
    public Result<Roadbook> plan(@Valid @RequestBody BookRequest request) {
        return Result.ok(planner.plan(request));
    }

    @PostMapping("/gpx")
    public Result<String> export(@Valid @RequestBody Roadbook book) {
        return Result.ok(gpx.write(book));
    }

    @GetMapping
    public Result<List<BookLibrary.Entry>> list(@AuthenticationPrincipal LoginPrincipal user) {
        return Result.ok(library.list(user.userId()));
    }

    @PostMapping
    public Result<BookLibrary.Entry> save(@AuthenticationPrincipal LoginPrincipal user, @Valid @RequestBody Roadbook book) {
        return Result.ok(library.save(user.userId(), book));
    }

    @DeleteMapping("/{id}")
    public Result<Void> remove(@AuthenticationPrincipal LoginPrincipal user, @PathVariable long id) {
        library.remove(user.userId(), id);
        return Result.ok();
    }
}
