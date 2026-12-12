import { deflateRawSync } from 'node:zlib';

function escapeXml(value: string): string {
  const xmlSafeText = Array.from(value).filter(character => {
    const codePoint = character.codePointAt(0)!;
    return codePoint === 0x09 || codePoint === 0x0A || codePoint === 0x0D ||
      (codePoint >= 0x20 && codePoint <= 0xD7FF) ||
      (codePoint >= 0xE000 && codePoint <= 0xFFFD) ||
      (codePoint >= 0x10000 && codePoint <= 0x10FFFF);
  }).join('');
  return xmlSafeText.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;').replace(/'/g, '&apos;');
}

function crc32(data: Buffer): number {
  let crc = 0xffffffff;
  for (const byte of data) {
    crc ^= byte;
    for (let bit = 0; bit < 8; bit += 1) {
      crc = (crc >>> 1) ^ ((crc & 1) ? 0xedb88320 : 0);
    }
  }
  return (crc ^ 0xffffffff) >>> 0;
}

function zipFiles(files: Array<{ name: string; content: string }>): Buffer {
  const localParts: Buffer[] = [];
  const centralParts: Buffer[] = [];
  let localOffset = 0;

  for (const file of files) {
    const name = Buffer.from(file.name, 'utf8');
    const source = Buffer.from(file.content, 'utf8');
    const compressed = deflateRawSync(source);
    const checksum = crc32(source);

    const local = Buffer.alloc(30);
    local.writeUInt32LE(0x04034b50, 0);
    local.writeUInt16LE(20, 4);
    local.writeUInt16LE(0x0800, 6);
    local.writeUInt16LE(8, 8);
    local.writeUInt32LE(checksum, 14);
    local.writeUInt32LE(compressed.length, 18);
    local.writeUInt32LE(source.length, 22);
    local.writeUInt16LE(name.length, 26);
    localParts.push(local, name, compressed);

    const central = Buffer.alloc(46);
    central.writeUInt32LE(0x02014b50, 0);
    central.writeUInt16LE(20, 4);
    central.writeUInt16LE(20, 6);
    central.writeUInt16LE(0x0800, 8);
    central.writeUInt16LE(8, 10);
    central.writeUInt32LE(checksum, 16);
    central.writeUInt32LE(compressed.length, 20);
    central.writeUInt32LE(source.length, 24);
    central.writeUInt16LE(name.length, 28);
    central.writeUInt32LE(localOffset, 42);
    centralParts.push(central, name);

    localOffset += local.length + name.length + compressed.length;
  }

  const centralDirectory = Buffer.concat(centralParts);
  const end = Buffer.alloc(22);
  end.writeUInt32LE(0x06054b50, 0);
  end.writeUInt16LE(files.length, 8);
  end.writeUInt16LE(files.length, 10);
  end.writeUInt32LE(centralDirectory.length, 12);
  end.writeUInt32LE(localOffset, 16);
  return Buffer.concat([...localParts, centralDirectory, end]);
}

export interface ProfileResumeSource {
  fullName: string;
  email: string;
  profile: {
    headline?: string | null;
    bio?: string | null;
    location?: string | null;
    education?: string | null;
    experience_years?: number | null;
    target_role?: string | null;
  } | null;
  skills: Array<{ name: string; proficiency_level: number; verified: number }>;
  workExperiences: Array<{
    company_name: string; job_title: string; employment_type?: string | null;
    location?: string | null; start_date: string; end_date?: string | null;
    is_current: number; description?: string | null;
  }>;
  projects: Array<{
    title: string;
    description?: string | null;
    repository_url?: string | null;
    live_url?: string | null;
    status?: string | null;
    technologies?: string | null;
  }>;
}

export function buildProfileResumeText(source: ProfileResumeSource): string {
  const profile = source.profile;
  const projects = source.projects.filter(project =>
    !String(project.repository_url || '').toLowerCase().includes('github.com/alexchen/')
  );
  const lines: string[] = [];
  const name = source.fullName.trim() || 'NAME NOT PROVIDED';
  lines.push(name.toUpperCase());
  if (profile?.headline?.trim()) lines.push(profile.headline.trim());
  if (profile?.target_role?.trim()) lines.push(`TARGET ROLE: ${profile.target_role.trim()}`);
  const contact = [source.email, profile?.location].filter(value => Boolean(value?.trim()));
  if (contact.length) lines.push(contact.join(' | '));
  lines.push('');

  if (profile?.bio?.trim()) {
    lines.push('PROFESSIONAL SUMMARY', profile.bio.trim(), '');
  }
  if (profile?.education?.trim()) {
    lines.push('EDUCATION', profile.education.trim(), '');
  }

  lines.push('EXPERIENCE');
  if (source.workExperiences.length) {
    source.workExperiences.forEach(entry => {
      lines.push(`${entry.job_title} — ${entry.company_name}`);
      lines.push(`${entry.start_date} – ${entry.is_current === 1 ? 'Present' : entry.end_date || 'End date not supplied'}`);
      if (entry.employment_type) lines.push(`Employment type: ${entry.employment_type.replace(/_/g, ' ')}`);
      if (entry.location?.trim()) lines.push(entry.location.trim());
      if (entry.description?.trim()) lines.push(entry.description.trim());
      lines.push('User-entered experience; not independently verified.', '');
    });
  } else {
    const years = Number(profile?.experience_years || 0);
    if (years > 0) lines.push(`Profile-reported experience: ${years} years.`);
    else lines.push('No professional work history has been added to this profile.');
    lines.push('Employer names, job titles, dates and achievements are not stored and have not been invented.', '');
  }

  lines.push('SKILLS');
  if (source.skills.length === 0) lines.push('No skills have been added.');
  else {
    source.skills.forEach(skill => {
      const evidence = skill.verified === 1 ? 'verified evidence' : 'self-reported';
      lines.push(`${skill.name} (Level ${skill.proficiency_level}; ${evidence})`);
    });
  }
  lines.push('');

  if (projects.length) {
    lines.push('PROJECTS');
    projects.forEach(project => {
      lines.push(project.title);
      if (project.status) lines.push(`Status: ${project.status.replace(/_/g, ' ')}`);
      if (project.description?.trim()) lines.push(project.description.trim());
      if (project.technologies?.trim()) lines.push(`Technologies: ${project.technologies.trim()}`);
      if (project.repository_url?.trim()) lines.push(`Repository: ${project.repository_url.trim()}`);
      if (project.live_url?.trim()) lines.push(`Live demo: ${project.live_url.trim()}`);
      lines.push('');
    });
  }

  lines.push('REVIEW BEFORE SHARING');
  lines.push('This draft uses only the saved profile, skill and project records. Verify every detail and add complete employment history before submitting.');
  return lines.join('\n').trim();
}

/**
 * Creates a standards-compliant DOCX containing only the extracted text supplied
 * by the authenticated owner. It does not invent profile, employer, or education data.
 */
export function createResumeDocx(resumeText: string): Buffer {
  const lines = resumeText.replace(/\r\n?/g, '\n').split('\n');
  const firstContentIndex = lines.findIndex(line => line.trim().length > 0);
  const paragraphs = lines.map((line, index) => {
    const trimmed = line.trim();
    if (!trimmed) return '<w:p/>';
    const isTitle = index === firstContentIndex;
    const isHeading = !isTitle && trimmed.length <= 60 && (
      /^[A-Z0-9 &/(),.-]+$/.test(trimmed) || /^(SUMMARY|PROFILE|EXPERIENCE|WORK EXPERIENCE|EDUCATION|SKILLS|PROJECTS|CERTIFICATIONS|ACHIEVEMENTS)$/i.test(trimmed)
    );
    const style = isTitle ? '<w:pPr><w:pStyle w:val="Title"/></w:pPr>'
      : isHeading ? '<w:pPr><w:pStyle w:val="Heading1"/></w:pPr>' : '';
    return `<w:p>${style}<w:r><w:t xml:space="preserve">${escapeXml(line)}</w:t></w:r></w:p>`;
  }).join('');

  const documentXml = `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:body>${paragraphs}
    <w:sectPr><w:pgSz w:w="12240" w:h="15840"/><w:pgMar w:top="1080" w:right="1080" w:bottom="1080" w:left="1080"/></w:sectPr>
  </w:body>
</w:document>`;
  const stylesXml = `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/><w:rPr><w:rFonts w:ascii="Arial" w:hAnsi="Arial"/><w:sz w:val="21"/></w:rPr></w:style>
  <w:style w:type="paragraph" w:styleId="Title"><w:name w:val="Title"/><w:basedOn w:val="Normal"/><w:rPr><w:b/><w:sz w:val="32"/></w:rPr></w:style>
  <w:style w:type="paragraph" w:styleId="Heading1"><w:name w:val="heading 1"/><w:basedOn w:val="Normal"/><w:rPr><w:b/><w:sz w:val="25"/></w:rPr></w:style>
</w:styles>`;
  return zipFiles([
    { name: '[Content_Types].xml', content: `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
  <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
</Types>` },
    { name: '_rels/.rels', content: `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>` },
    { name: 'word/document.xml', content: documentXml },
    { name: 'word/styles.xml', content: stylesXml },
    { name: 'word/_rels/document.xml.rels', content: `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>` }
  ]);
}
