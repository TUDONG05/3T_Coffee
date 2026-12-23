package threet.coffee.identity.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import threet.coffee.identity.exception.InvalidAvatarException;

/** Validates uploaded avatar bytes by content, never by the client-supplied name or content type. */
public final class AvatarImage {

    static final int MAX_BYTES = 2 * 1024 * 1024;
    private static final int MAX_DIMENSION = 4096;

    private AvatarImage() {
    }

    /** Returns the detected MIME type, or throws when the bytes are not an allowed, decodable image. */
    static String detect(byte[] bytes) {
        if (bytes == null || bytes.length == 0) throw new InvalidAvatarException("Vui lòng chọn một ảnh.");
        if (bytes.length > MAX_BYTES) throw tooLarge();
        if (startsWith(bytes, 0xFF, 0xD8, 0xFF)) return checkDecodable(bytes, "image/jpeg");
        if (startsWith(bytes, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)) return checkDecodable(bytes, "image/png");
        if (bytes.length > 12 && startsWith(bytes, 'R', 'I', 'F', 'F') && bytes[8] == 'W' && bytes[9] == 'E'
                && bytes[10] == 'B' && bytes[11] == 'P') return "image/webp";
        throw new InvalidAvatarException("Chỉ hỗ trợ ảnh JPG, PNG hoặc WebP.");
    }

    public static InvalidAvatarException tooLarge() {
        return new InvalidAvatarException("Ảnh quá lớn. Vui lòng chọn ảnh nhỏ hơn 2 MB.");
    }

    private static String checkDecodable(byte[] bytes, String type) {
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new InvalidAvatarException("Không đọc được ảnh. Vui lòng chọn ảnh khác.");
            ImageReader reader = readers.next();
            try {
                reader.setInput(input);
                if (reader.getWidth(0) > MAX_DIMENSION || reader.getHeight(0) > MAX_DIMENSION) {
                    throw new InvalidAvatarException("Kích thước ảnh quá lớn (tối đa 4096 x 4096 px).");
                }
            } finally {
                reader.dispose();
            }
            return type;
        } catch (IOException | RuntimeException ex) {
            if (ex instanceof InvalidAvatarException invalid) throw invalid;
            throw new InvalidAvatarException("Không đọc được ảnh. Vui lòng chọn ảnh khác.");
        }
    }

    private static boolean startsWith(byte[] bytes, int... prefix) {
        if (bytes.length < prefix.length) return false;
        for (int i = 0; i < prefix.length; i++) if ((bytes[i] & 0xFF) != prefix[i]) return false;
        return true;
    }
}
