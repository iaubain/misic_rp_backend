package rw.misic.parkingmanager.payment.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import rw.misic.parkingmanager.payment.models.common.PaymentMethodDto;
import rw.misic.parkingmanager.payment.models.database.parking_manager.PaymentMethod;
import rw.misic.parkingmanager.payment.service.common.PaymentMethodService;
import rw.misic.parkingmanager.utilities.api.ApiResponse;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/payment/method")
@Tag(name = "PaymentMethod", description = "Payment methods — form + mapping to an integration template")
public class PaymentMethodController {

    private final PaymentMethodService service;

    public PaymentMethodController(PaymentMethodService service) { this.service = service; }

    @Operation(summary = "Create a payment method")
    @PostMapping
    public ApiResponse<PaymentMethod> create(@RequestHeader Map<String, String> h, @Valid @RequestBody PaymentMethodDto req) {
        return ApiResponse.ok(service.create(RequestBaseData.fromHeaders(h), req));
    }

    @PostMapping("/batch")
    public ApiResponse<List<PaymentMethod>> createBulk(@RequestHeader Map<String, String> h, @Valid @RequestBody List<PaymentMethodDto> req) {
        return ApiResponse.ok(service.createBulk(RequestBaseData.fromHeaders(h), req));
    }

    @GetMapping("/{id}")
    public ApiResponse<PaymentMethod> getById(@RequestHeader Map<String, String> h, @PathVariable String id) {
        return ApiResponse.ok(service.getById(RequestBaseData.fromHeaders(h), id));
    }

    @PostMapping("/filter")
    public ApiResponse<PageResponse<PaymentMethod>> filter(@RequestHeader Map<String, String> h, @RequestBody FilterRequest f) {
        return ApiResponse.ok(service.filter(RequestBaseData.fromHeaders(h), f));
    }

    @PutMapping("/{id}")
    public ApiResponse<PaymentMethod> update(@RequestHeader Map<String, String> h, @PathVariable String id, @Valid @RequestBody PaymentMethodDto req) {
        return ApiResponse.ok(service.update(RequestBaseData.fromHeaders(h), id, req));
    }

    @PatchMapping("/{id}")
    public ApiResponse<PaymentMethod> patch(@RequestHeader Map<String, String> h, @PathVariable String id, @RequestBody Map<String, Object> p) {
        return ApiResponse.ok(service.patch(RequestBaseData.fromHeaders(h), id, p));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<PaymentMethod> delete(@RequestHeader Map<String, String> h, @PathVariable String id) {
        return ApiResponse.ok(service.delete(RequestBaseData.fromHeaders(h), id));
    }
}
