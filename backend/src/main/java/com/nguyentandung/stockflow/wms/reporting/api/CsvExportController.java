package com.nguyentandung.stockflow.wms.reporting.api;

import com.nguyentandung.stockflow.wms.reporting.application.CsvExports;
import java.nio.charset.StandardCharsets;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class CsvExportController {
    private static final MediaType CSV = new MediaType("text","csv",StandardCharsets.UTF_8);
    private final CsvExports exports;

    CsvExportController(CsvExports exports) {
        this.exports = exports;
    }

    @GetMapping("/api/v1/reports/exports/{report}")
    ResponseEntity<byte[]> export(@PathVariable String report, @RequestParam MultiValueMap<String,String> filters) {
        var file = exports.read(report,filters);
        return ResponseEntity.ok().contentType(CSV).contentLength(file.bytes().length).cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(file.filename()).build().toString())
                .body(file.bytes());
    }
}
