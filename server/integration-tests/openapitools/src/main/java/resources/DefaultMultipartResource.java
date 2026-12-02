package resources;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;

import org.acme.multipart.model.UploadedFile;
import org.acme.multipart.resources.DefaultResource;

import io.smallrye.mutiny.Uni;

public class DefaultMultipartResource implements DefaultResource {

    @Override
    public Uni<UploadedFile> uploadFile(UploadFileMultipartForm multipartForm) {
        try {
            String content = Files.readString(multipartForm._file.toPath());
            return Uni.createFrom().item(new UploadedFile()
                    .description(multipartForm.description)
                    .content(content));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
