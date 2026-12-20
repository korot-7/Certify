package ru.certify.listings;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ru.certify.common.PageResponse;
import ru.certify.security.CurrentUser;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class ListingController {

    private final ListingService listings;

    public ListingController(ListingService listings) {
        this.listings = listings;
    }

    public record PriceRequest(@NotNull Long price) {
    }

    @GetMapping("/listings")
    public ListingService.CatalogPage catalog(
            @RequestParam(name = "store_id", required = false) UUID storeId,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String q,
            @RequestParam(name = "face_min", required = false) Long faceMin,
            @RequestParam(name = "face_max", required = false) Long faceMax,
            @RequestParam(name = "min_discount", required = false) Integer minDiscount,
            @RequestParam(name = "expires_after", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate expiresAfter,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) Integer limit,
            @RequestParam(required = false) String cursor) {
        return listings.catalog(new ListingService.CatalogQuery(storeId, category, q, faceMin, faceMax, minDiscount,
                expiresAfter, sort, limit, cursor));
    }

    @GetMapping("/listings/{id}")
    public ListingViews.ListingCard card(@PathVariable UUID id) {
        return listings.publicCard(id, CurrentUser.optional());
    }

    @GetMapping("/listings/{id}/similar")
    public List<ListingViews.ListingCard> similar(@PathVariable UUID id) {
        return listings.similar(listings.get(id));
    }

    @PostMapping("/listings")
    @ResponseStatus(HttpStatus.CREATED)
    public ListingService.CreateResult create(@RequestBody ListingService.CreateRequest request) {
        return listings.create(CurrentUser.get(), request);
    }

    @PatchMapping("/listings/{id}")
    public ListingViews.MyListing changePrice(@PathVariable UUID id, @Valid @RequestBody PriceRequest request) {
        return listings.changePrice(CurrentUser.get().id(), id, request.price());
    }

    @PostMapping("/listings/{id}/withdraw")
    public ListingViews.MyListing withdraw(@PathVariable UUID id) {
        return listings.withdraw(CurrentUser.get().id(), id);
    }

    @PostMapping("/listings/{id}/accept-balance")
    public ListingViews.MyListing acceptBalance(@PathVariable UUID id, @Valid @RequestBody PriceRequest request) {
        return listings.acceptApiBalance(CurrentUser.get().id(), id, request.price());
    }

    @GetMapping("/me/listings")
    public PageResponse<ListingViews.MyListing> mine(@RequestParam(required = false) String status,
                                                     @RequestParam(required = false) Integer limit,
                                                     @RequestParam(required = false) String cursor) {
        return listings.mine(CurrentUser.get().id(), status, limit, cursor);
    }
}
