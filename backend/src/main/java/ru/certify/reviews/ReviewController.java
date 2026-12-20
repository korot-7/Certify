package ru.certify.reviews;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ru.certify.common.PageResponse;
import ru.certify.security.CurrentUser;
import ru.certify.users.UserService;
import ru.certify.users.UserViews;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class ReviewController {

    private final ReviewService reviews;
    private final UserService users;

    public ReviewController(ReviewService reviews, UserService users) {
        this.reviews = reviews;
        this.users = users;
    }

    public record ReviewRequest(Integer score, String text) {
    }

    @PostMapping("/deals/{id}/review")
    @ResponseStatus(HttpStatus.CREATED)
    public ReviewService.ReviewView review(@PathVariable UUID id, @RequestBody ReviewRequest r) {
        return reviews.create(CurrentUser.get().id(), id, r.score(), r.text());
    }

    @GetMapping("/users/{id}")
    public UserViews.PublicUser user(@PathVariable UUID id) {
        return users.publicUser(id);
    }

    @GetMapping("/users/{id}/reviews")
    public PageResponse<ReviewService.ReviewView> userReviews(@PathVariable UUID id,
                                                              @RequestParam(required = false) Integer limit,
                                                              @RequestParam(required = false) String cursor) {
        return reviews.forUser(id, limit, cursor);
    }
}
