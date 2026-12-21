import PhotosUI
import SwiftUI

@MainActor
final class PhotoUploads: ObservableObject {
    @Published var keys: [String] = []
    @Published var previews: [UIImage] = []
    @Published var uploading = false
    @Published var error: String?

    func clear() {
        keys = []
        previews = []
    }

    func upload(_ item: PhotosPickerItem, purpose: String, api: APIClient) async {
        uploading = true
        error = nil
        defer { uploading = false }
        do {
            guard let data = try await item.loadTransferable(type: Data.self), let image = UIImage(data: data) else {
                error = "Не удалось прочитать изображение"
                return
            }
            let scaled = Self.downscale(image, maxSide: 2048)
            guard let jpeg = scaled.jpegData(compressionQuality: 0.85) else { return }
            let key = try await api.upload(purpose: purpose, data: jpeg)
            keys.append(key)
            previews.append(scaled)
        } catch {
            self.error = error.localizedDescription
        }
    }

    private static func downscale(_ image: UIImage, maxSide: CGFloat) -> UIImage {
        let side = max(image.size.width, image.size.height)
        guard side > maxSide else { return image }
        let scale = maxSide / side
        let size = CGSize(width: image.size.width * scale, height: image.size.height * scale)
        return UIGraphicsImageRenderer(size: size).image { _ in image.draw(in: CGRect(origin: .zero, size: size)) }
    }
}

struct PhotoAttachments: View {
    @EnvironmentObject var state: AppState
    @ObservedObject var uploads: PhotoUploads
    let purpose: String
    var title = "Прикрепить фото"
    @State private var item: PhotosPickerItem? = nil

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            if !uploads.previews.isEmpty {
                HStack(spacing: 8) {
                    ForEach(Array(uploads.previews.enumerated()), id: \.offset) { _, image in
                        Image(uiImage: image).resizable().scaledToFill().frame(width: 64, height: 64).clipShape(RoundedRectangle(cornerRadius: 8))
                    }
                }
            }
            if uploads.uploading { Text("Загружаем фото…").font(Typo.secondary).foregroundStyle(Palette.ink600) }
            ErrorBanner(message: uploads.error)
            PhotosPicker(selection: $item, matching: .images) {
                Text(title)
                    .font(Typo.button)
                    .frame(maxWidth: .infinity, minHeight: 52)
                    .foregroundStyle(Palette.primary)
                    .overlay(RoundedRectangle(cornerRadius: 12).stroke(Palette.primary, lineWidth: 1.5))
            }
            .disabled(uploads.uploading)
        }
        .onChange(of: item) { _, newItem in
            guard let newItem else { return }
            Task {
                await uploads.upload(newItem, purpose: purpose, api: state.api)
                item = nil
            }
        }
    }
}
