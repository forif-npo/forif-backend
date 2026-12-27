package org.forif_backend.web.product;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.RequiredArgsConstructor;
import org.forif_backend.application.product.ProductService;
import org.forif_backend.application.product.dto.UpdateProductCommand;
import org.forif_backend.common.dto.response.ApiResponse;
import org.forif_backend.application.product.dto.ProductInfo;
import org.forif_backend.domain.product.ProductOperationStatus;
import org.forif_backend.web.product.dto.AdminProductResponse;
import org.hibernate.validator.constraints.Length;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@Tag(name = "서비스 관리 (운영진)", description = "서비스 등록 신청 검토 및 게시 관리 API")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/products")
@PreAuthorize("hasRole('ADMIN')")
public class AdminProductController {

    private final ProductService productService;

    @Operation(summary = "서비스 전체 목록 (운영진)", description = "검토 대기 신청을 포함한 모든 서비스를 조회합니다.")
    @GetMapping
    public ResponseEntity<ApiResponse<List<AdminProductResponse>>> getAllProducts() {
        return ResponseEntity.ok(
                ApiResponse.success(AdminProductResponse.fromList(productService.getAllProducts())));
    }

    @Operation(summary = "등록 신청 승인", description = "검토 대기 신청을 승인하고 운영 상태를 LIVE로 설정합니다.")
    @PatchMapping("/{productId}/approve")
    public ResponseEntity<ApiResponse<Void>> approveProduct(
            @Parameter(description = "서비스 ID") @PathVariable Integer productId
    ) {
        productService.approveProduct(productId);
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @Operation(summary = "등록 신청 반려", description = "검토 대기 신청을 사유와 함께 반려합니다.")
    @PatchMapping("/{productId}/reject")
    public ResponseEntity<ApiResponse<Void>> rejectProduct(
            @Parameter(description = "서비스 ID") @PathVariable Integer productId,
            @Valid @RequestBody RejectProductRequest request
    ) {
        productService.rejectProduct(productId, request.getRejectReason());
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @Operation(summary = "운영 상태 변경", description = "승인된 서비스의 운영 상태(LIVE/PAUSED)를 변경합니다.")
    @PatchMapping("/{productId}/operation-status")
    public ResponseEntity<ApiResponse<Void>> changeProductOperationStatus(
            @Parameter(description = "서비스 ID") @PathVariable Integer productId,
            @Valid @RequestBody UpdateProductOperationStatusRequest request
    ) {
        productService.changeProductOperationStatus(productId, request.getOperationStatus());
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @Operation(summary = "서비스 정보 수정", description = "서비스의 소개·링크·기술 스택 등을 수정합니다. 전달하지 않은 필드는 변경되지 않습니다.")
    @PatchMapping("/{productId}")
    public ResponseEntity<ApiResponse<AdminProductResponse>> updateProduct(
            @Parameter(description = "서비스 ID") @PathVariable Integer productId,
            @Valid @RequestBody UpdateProductRequest request
    ) {
        ProductInfo info = productService.updateProduct(productId, request.toCommand());
        return ResponseEntity.ok(ApiResponse.success(AdminProductResponse.from(info)));
    }

    @Operation(summary = "썸네일 등록·교체", description = "서비스 대표 이미지를 등록하거나 교체합니다. 50MB 이하 이미지 파일만 허용됩니다.")
    @PostMapping(value = "/{productId}/thumbnail", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<ThumbnailResponse>> updateThumbnail(
            @Parameter(description = "서비스 ID") @PathVariable Integer productId,
            @RequestPart("file") MultipartFile file
    ) {
        String thumbnailUrl = productService.updateThumbnail(productId, file);
        return ResponseEntity.ok(ApiResponse.success(new ThumbnailResponse(thumbnailUrl)));
    }

    @Operation(summary = "썸네일 삭제", description = "등록된 대표 이미지를 제거합니다. 제거하면 기본 플레이스홀더가 표시됩니다.")
    @DeleteMapping("/{productId}/thumbnail")
    public ResponseEntity<ApiResponse<Void>> deleteThumbnail(
            @Parameter(description = "서비스 ID") @PathVariable Integer productId
    ) {
        productService.deleteThumbnail(productId);
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @Operation(summary = "서비스 삭제", description = "서비스를 삭제합니다. 검토 대기·반려 상태의 등록 신청도 같은 방식으로 지울 수 있으며, 삭제하면 되돌릴 수 없습니다.")
    @DeleteMapping("/{productId}")
    public ResponseEntity<ApiResponse<Void>> deleteProduct(
            @Parameter(description = "서비스 ID") @PathVariable Integer productId
    ) {
        productService.deleteProduct(productId);
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class RejectProductRequest {
        @NotBlank
        @Length(max = 500)
        private String rejectReason;
    }

    public record ThumbnailResponse(String thumbnailUrl) {
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class UpdateProductRequest {
        @Length(max = 100)
        private String name;

        @Length(max = 200)
        private String oneLiner;

        @Length(max = 2000)
        private String description;

        @Length(max = 100)
        private String sourceLabel;

        @Size(max = 10)
        private List<String> tags;

        @Size(max = 10)
        private List<String> techStack;

        @Length(max = 300)
        private String serviceUrl;

        @Length(max = 300)
        private String githubUrl;

        public UpdateProductCommand toCommand() {
            return new UpdateProductCommand(name, oneLiner, description, sourceLabel,
                    tags, techStack, serviceUrl, githubUrl);
        }
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class UpdateProductOperationStatusRequest {
        @NotNull
        private ProductOperationStatus operationStatus;
    }
}
