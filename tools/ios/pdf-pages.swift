// Turns every page of every PDF in a folder into a PNG, to look at what the iPhone's report really drew.
//
//     swift tools/ios/pdf-pages.swift <folder of PDFs> <folder for PNGs>
//
// Writes <name>-p1.png, <name>-p2.png, ... at twice the page's size, on white. Runs on macOS (CI's runner has Xcode).
import CoreGraphics
import Foundation
import ImageIO
import UniformTypeIdentifiers

let args = CommandLine.arguments
guard args.count == 3 else {
    FileHandle.standardError.write(Data("usage: pdf-pages.swift <pdf folder> <png folder>\n".utf8))
    exit(2)
}
let input = URL(fileURLWithPath: args[1], isDirectory: true)
let output = URL(fileURLWithPath: args[2], isDirectory: true)
try FileManager.default.createDirectory(at: output, withIntermediateDirectories: true)

let pdfs = try FileManager.default.contentsOfDirectory(at: input, includingPropertiesForKeys: nil)
    .filter { $0.pathExtension == "pdf" }
    .sorted { $0.lastPathComponent < $1.lastPathComponent }
if pdfs.isEmpty {
    FileHandle.standardError.write(Data("no PDFs in \(input.path)\n".utf8))
    exit(1)
}

let scale: CGFloat = 2
for pdf in pdfs {
    guard let doc = CGPDFDocument(pdf as CFURL), doc.numberOfPages > 0 else {
        FileHandle.standardError.write(Data("cannot read \(pdf.lastPathComponent)\n".utf8))
        exit(1)
    }
    for number in 1...doc.numberOfPages {
        let page = doc.page(at: number)!
        let box = page.getBoxRect(.mediaBox)
        let context = CGContext(
            data: nil, width: Int(box.width * scale), height: Int(box.height * scale), bitsPerComponent: 8, bytesPerRow: 0,
            space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!
        context.setFillColor(CGColor(red: 1, green: 1, blue: 1, alpha: 1))
        context.fill(CGRect(x: 0, y: 0, width: box.width * scale, height: box.height * scale))
        context.scaleBy(x: scale, y: scale)
        context.drawPDFPage(page)
        let name = pdf.deletingPathExtension().lastPathComponent + "-p\(number).png"
        let file = output.appendingPathComponent(name)
        let destination = CGImageDestinationCreateWithURL(file as CFURL, UTType.png.identifier as CFString, 1, nil)!
        CGImageDestinationAddImage(destination, context.makeImage()!, nil)
        CGImageDestinationFinalize(destination)
        print("\(pdf.lastPathComponent) page \(number) of \(doc.numberOfPages) -> \(name)")
    }
}
