package rw.misic.parkingmanager.payment.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import rw.misic.parkingmanager.payment.config.PaymentProperties;
import rw.misic.parkingmanager.payment.models.common.PaymentConfigDto;
import rw.misic.parkingmanager.utilities.api.ApiResponse;

/**
 * Public read-only snapshot of payment-related knobs the mobile needs to shape its UI
 * (e.g. whether to let the user type an amount above the computed payable). No auth —
 * the information is framework-level and non-sensitive.
 */
@RestController
@RequestMapping("/api/v1/payment")
@Tag(name = "PaymentConfig", description = "Public payment configuration snapshot")
public class PaymentConfigController {

    private final PaymentProperties props;

    public PaymentConfigController(PaymentProperties props) {
        this.props = props;
    }

    @Operation(summary = "Public payment config — includes prepaymentEnabled flag")
    @GetMapping("/config")
    public ApiResponse<PaymentConfigDto> config() {
        return ApiResponse.ok(new PaymentConfigDto(props.isPrepaymentEnabled()));
    }
}
