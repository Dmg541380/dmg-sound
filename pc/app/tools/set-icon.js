/* Pone el icono y los datos de versión en el .exe sin necesidad de Windows ni
   wine: resedit reescribe los recursos del ejecutable en JavaScript puro. */
const fs = require("fs");
const path = require("path");
const { Data, NtExecutable, NtExecutableResource, Resource } = require("resedit");

const exePath = path.join(__dirname, "..", "..", "dist", "win-unpacked", "DMG Sound.exe");
const icoPath = path.join(__dirname, "..", "build", "icon.ico");

const exe = NtExecutable.from(fs.readFileSync(exePath));
const res = NtExecutableResource.from(exe);

const ico = Data.IconFile.from(fs.readFileSync(icoPath));
Resource.IconGroupEntry.replaceIconsForResource(
  res.entries, 1, 1033, ico.icons.map(i => i.data)
);

const vis = Resource.VersionInfo.fromEntries(res.entries);
const vi = vis.length ? vis[0] : Resource.VersionInfo.createEmpty();
vi.setFileVersion(1, 2, 3, 0);
vi.setProductVersion(1, 2, 3, 0);
vi.setStringValues({ lang: 1033, codepage: 1200 }, {
  FileDescription: "DMG Sound",
  ProductName: "DMG Sound",
  CompanyName: "Diego Garcia",
  LegalCopyright: "Diego Garcia - MIT",
  OriginalFilename: "DMG Sound.exe",
  InternalName: "DMG Sound"
});
vi.outputToResourceEntries(res.entries);

res.outputResource(exe);
fs.writeFileSync(exePath, Buffer.from(exe.generate()));
console.log("icono y version escritos en", path.basename(exePath));
