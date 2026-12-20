package de.tiktak.grocman.files.api;

import de.tiktak.grocman.files.domain.FileMetadata;
import de.tiktak.grocman.files.domain.FileService;
import de.tiktak.grocman.security.domain.AuthenticatedEndpoint;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import java.net.URI;
import org.jspecify.annotations.Nullable;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRange;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Files (API-C-10, E6): upload, download with cache headers, metadata. No list and no delete: the module that refers
 * to a file deletes it through {@code files.domain.FileService}.
 */
@RestController
@RequestMapping(FileController.PATH)
@Tag(name = "files")
public class FileController {

    static final String PATH = "/api/v1/files";
    private static final String ANY_ETAG = "*";

    private final FileService files;
    private final FileMapper mapper;

    public FileController(FileService files, FileMapper mapper) {
        this.files = files;
        this.mapper = mapper;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RequiresPermission({Permission.MASTERDATA_WRITE, Permission.RECIPE_WRITE, Permission.MEALPLAN_WRITE,
        Permission.SETTINGS_ADMIN})
    @Operation(summary = "Upload one file (multipart part 'file'), at most 10 MiB; JPEG, PNG, WebP, GIF, PDF or audio "
            + "(MP4, Ogg, WebM, MP3, WAV), recognised from the content",
            responses = @ApiResponse(responseCode = "201", description = "Stored; Location points to the content"))
    @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<FileResponse> upload(@RequestPart(FileService.FILE_FIELD) MultipartFile file)
            throws IOException {
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        FileMetadata stored = files.store(name, file.getBytes());
        return ResponseEntity.created(URI.create(PATH + "/" + stored.id())).body(mapper.toResponse(stored));
    }

    @GetMapping("/{id}")
    @AuthenticatedEndpoint
    @Operation(summary = "Content of a file with ETag (If-None-Match → 304), long private caching and byte ranges",
            responses = {
                @ApiResponse(responseCode = "200", description = "The content",
                        content = @Content(mediaType = MediaType.ALL_VALUE,
                                schema = @Schema(type = "string", format = "binary"))),
                @ApiResponse(responseCode = "206", description = "The requested byte ranges (Range header): one "
                        + "range with Content-Range, several as multipart/byteranges",
                        content = @Content(mediaType = MediaType.ALL_VALUE,
                                schema = @Schema(type = "string", format = "binary"))),
                @ApiResponse(responseCode = "304", description = "Not modified: If-None-Match matches the ETag; "
                        + "no body", content = @Content),
                @ApiResponse(responseCode = "416", description = "No requested range lies in the content; "
                        + "Content-Range names its size; no body", content = @Content)})
    public ResponseEntity<Resource> download(@PathVariable long id,
            @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) @Nullable String ifNoneMatch,
            @RequestHeader(value = HttpHeaders.RANGE, required = false) @Nullable String range) {
        FileMetadata metadata = files.metadata(id);
        HttpHeaders headers = DownloadHeaders.forContent(metadata);
        StoredFileResource resource = new StoredFileResource(metadata, () -> files.content(id).content());
        // Spring MVC answers lists and weak tags itself, but not "*", which matches every existing file (RFC 9110).
        if (ifNoneMatch != null && ANY_ETAG.equals(ifNoneMatch.strip())) {
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED).headers(headers).build();
        }
        // Spring MVC would send the whole file with its 416.
        if (range != null && !isSatisfiable(range, resource)) {
            return ResponseEntity.status(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE)
                    .header(HttpHeaders.CONTENT_RANGE, "bytes */" + metadata.size()).build();
        }
        return ResponseEntity.ok().headers(headers).body(resource);
    }

    private static boolean isSatisfiable(String range, Resource resource) {
        try {
            HttpRange.toResourceRegions(HttpRange.parseRanges(range), resource);
            return true;
        } catch (IllegalArgumentException unsatisfiable) {
            return false;
        }
    }

    @GetMapping("/{id}/metadata")
    @AuthenticatedEndpoint
    @Operation(summary = "Name, type, size and checksum of a file, without its content")
    public FileResponse metadata(@PathVariable long id) {
        return mapper.toResponse(files.metadata(id));
    }
}
