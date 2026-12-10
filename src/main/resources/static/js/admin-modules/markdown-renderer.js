(function (window) {
    'use strict';

    var markdownItInstance = null;

    function init() {
        if (markdownItInstance || !window.markdownit) {
            return markdownItInstance;
        }

        markdownItInstance = window.markdownit({
            html: false,
            linkify: true,
            breaks: true,
            typographer: false
        });

        markdownItInstance.renderer.rules.image = function (tokens, idx) {
            var token=tokens[idx], src=token.attrGet('src') || '', alt=token.content || '图片';
            var thumb=/^https:\/\/img\.zxfhq\.cn\/files\/ai-images\/[0-9a-f-]{36}\.(?:png|jpe?g)$/i.test(src) ? src+'?imageView2/2/w/520/h/440/q/80/format/webp' : src;
            return '<span class="chat-image-card"><button type="button" class="chat-image-open" data-chat-image="true" data-chat-original="'+escapeHtml(src)+'" aria-label="查看大图"><img src="'+escapeHtml(thumb)+'" alt="'+escapeHtml(alt)+'" class="chat-content-image" loading="lazy"></button></span>';
        };
        markdownItInstance.renderer.rules.fence = renderCodeBlock;
        markdownItInstance.renderer.rules.code_block = renderCodeBlock;
        markdownItInstance.renderer.rules.link_open = function (tokens, idx, options, env, self) {
            var token = tokens[idx];
            var href = token.attrGet('href') || '';
            if (/^https?:\/\//i.test(href)) {
                token.attrSet('target', '_blank');
                token.attrSet('rel', 'noopener noreferrer');
            }
            return self.renderToken(tokens, idx, options);
        };

        if(window.document && !window.document.__chatImageFallbackBound){
            window.document.__chatImageFallbackBound=true;
            window.document.addEventListener('error',function(event){var image=event.target;if(!image || !image.classList || !image.classList.contains('chat-content-image'))return;var button=image.closest('[data-chat-original]'),original=button && button.getAttribute('data-chat-original');if(original && image.getAttribute('src')!==original)image.src=original;},true);
        }
        return markdownItInstance;
    }

    function render(content) {
        if (!content) {
            return '';
        }
        var md = init();
        if (!md) {
            return escapeHtml(String(content)).replace(/\n/g, '<br>');
        }
        var html = md.render(normalize(String(content)));
        if (window.DOMPurify) {
            return window.DOMPurify.sanitize(html, {
                ADD_ATTR: ['target', 'rel', 'data-code'],
                ADD_TAGS: ['button', 'span', 'i']
            });
        }
        return escapeHtml(String(content));
    }

    function renderCodeBlock(tokens, idx) {
        var token = tokens[idx];
        var code = token.content || '';
        var info = (token.info || '').trim().split(/\s+/)[0];
        var lang = info || 'plaintext';
        var highlighted = escapeHtml(code);

        if (window.hljs) {
            if (info && window.hljs.getLanguage(info)) {
                lang = info;
                highlighted = window.hljs.highlight(code, {language: info}).value;
            } else {
                lang = 'plaintext';
                highlighted = window.hljs.highlightAuto(code).value;
            }
        }

        return '<div class="code-block-wrapper">' +
            '<div class="code-block-header">' +
            '<span class="code-language">' + escapeHtml(lang) + '</span>' +
            '<button class="code-copy-btn copy-code-btn" data-code="' + escapeHtml(encodeURIComponent(code)) + '">' +
            '<i class="el-icon-document-copy"></i> <span>&#22797;&#21046;</span>' +
            '</button>' +
            '</div>' +
            '<pre class="code-block"><code class="hljs language-' + escapeHtml(lang) + '">' + highlighted + '</code></pre>' +
            '</div>\n';
    }

    function normalize(content) {
        if (!content) {
            return '';
        }
        var normalized = content.replace(/\r\n?/g, '\n');
        var lines = normalized.split('\n');
        var result = [];
        var plainLines = [];

        function flushPlainLines() {
            if (!plainLines.length) {
                return;
            }
            result.push(normalizeSegment(plainLines.join('\n')));
            plainLines = [];
        }

        for (var index = 0; index < lines.length; index++) {
            var fence = matchFenceStart(lines[index]);
            if (!fence) {
                plainLines.push(lines[index]);
                continue;
            }

            flushPlainLines();
            var fencedLines = [lines[index]];
            while (++index < lines.length) {
                fencedLines.push(lines[index]);
                if (isFenceEnd(lines[index], fence)) {
                    break;
                }
            }
            result.push(fencedLines.join('\n'));
        }
        flushPlainLines();
        return result.join('\n');
    }

    function normalizeSegment(segment) {
        var inlineCodeSpans = [];
        var text = segment.replace(/(`+)([\s\S]*?)\1/g, function (code) {
            var placeholder = '\uE000MD_CODE_' + inlineCodeSpans.length + '\uE001';
            inlineCodeSpans.push(code);
            return placeholder;
        });
        text = text.replace(/([^\n|])\s+(#{1,6}\s+\S)/g, '$1\n\n$2');
        text = text.replace(/([^\n|])\s+((?:-{3,}|\*{3,}|_{3,})(?=\s|$))/g, '$1\n\n$2');
        text = text.replace(/^(\s*)((?:-{3,}|\*{3,}|_{3,}))[\t ]+(\S.*)$/gm, '$1$2\n\n$3');
        text = text.replace(/([^\n|])[\t ]+(>\s+\S)/g, '$1\n\n$2');
        text = splitNumberedHeadingParagraphs(text);
        text = text.replace(/^(\s{0,3}\d{1,2}\.)(?=[\u4e00-\u9fa5A-Za-z_*])/gm, '$1 ');
        text = startInlinePipeTablesOnNewLine(text);
        text = text.replace(/\|\s+\|(?=\s*[\u4e00-\u9fa5A-Za-z0-9:`*_[\uFF08(\u3010\[-])/g, '|\n|');
        text = text.replace(/([\u3002\uFF01\uFF1F\uFF1B!?;])\s+([-*+]\s+\S)/g, '$1\n$2');
        text = text.replace(/([\u3002\uFF01\uFF1F\uFF1B;])\s*(\d{1,2}\.\s+)/g, '$1\n$2');
        text = text.replace(/([\u3002\uFF01\uFF1F\uFF1B;])\s*(\d{1,2}\.)(?=[\u4e00-\u9fa5A-Za-z_*])/g, '$1\n$2 ');
        text = text.replace(/([^\n#|])\s+(\d{1,2}\.\s+\S)/g, '$1\n\n$2');
        text = text.replace(/([^\n#|])\s+(\d{1,2}\.)(?=[\u4e00-\u9fa5A-Za-z_*])/g, '$1\n\n$2 ');
        text = escapeLeadingComparisonInEmphasis(text);
        text = removeOrphanBlankBlockquotes(text);
        text = repairMarkdownTables(text);
        text = text.replace(/\n{3,}/g, '\n\n');
        inlineCodeSpans.forEach(function (code, index) {
            var placeholder = '\uE000MD_CODE_' + index + '\uE001';
            var restoredCode = isPlaceholderInsidePipeLine(text, placeholder)
                ? escapeUnescapedPipes(code)
                : code;
            text = text.split(placeholder).join(restoredCode);
        });
        return text;
    }

    function isPlaceholderInsidePipeLine(text, placeholder) {
        var placeholderIndex = text.indexOf(placeholder);
        if (placeholderIndex < 0) {
            return false;
        }
        var lineStart = text.lastIndexOf('\n', placeholderIndex);
        var lineEnd = text.indexOf('\n', placeholderIndex);
        var line = text.substring(lineStart + 1, lineEnd < 0 ? text.length : lineEnd);
        return isPipeLine(line);
    }

    function escapeUnescapedPipes(value) {
        var source = String(value || '');
        var escaped = '';
        var slashCount = 0;
        for (var index = 0; index < source.length; index++) {
            var current = source.charAt(index);
            if (current === '|' && slashCount % 2 === 0) {
                escaped += '\\';
            }
            escaped += current;
            slashCount = current === '\\' ? slashCount + 1 : 0;
        }
        return escaped;
    }

    function matchFenceStart(line) {
        var match = /^ {0,3}(`{3,}|~{3,})(?:[^`].*)?$/.exec(line || '');
        return match ? match[1] : '';
    }

    function isFenceEnd(line, openingMarker) {
        var trimmed = String(line || '').trim();
        if (trimmed.length < openingMarker.length || trimmed.charAt(0) !== openingMarker.charAt(0)) {
            return false;
        }
        for (var index = 0; index < trimmed.length; index++) {
            if (trimmed.charAt(index) !== openingMarker.charAt(0)) {
                return false;
            }
        }
        return true;
    }

    function removeOrphanBlankBlockquotes(text) {
        var lines = text.split('\n');
        lines.forEach(function (line, index) {
            if (line.trim() !== '>') {
                return;
            }
            var previous = nearestNonEmptyLine(lines, index - 1, -1);
            var next = nearestNonEmptyLine(lines, index + 1, 1);
            if (!isBlockquoteLine(previous) || !isBlockquoteLine(next)) {
                lines[index] = '';
            }
        });
        return lines.join('\n');
    }

    function nearestNonEmptyLine(lines, start, direction) {
        for (var index = start; index >= 0 && index < lines.length; index += direction) {
            if (!isEmptyLine(lines[index])) {
                return lines[index];
            }
        }
        return '';
    }

    function isBlockquoteLine(line) {
        return !!line && line.trim().startsWith('>');
    }

    function escapeLeadingComparisonInEmphasis(text) {
        return text.replace(/(\*{1,3}|_{1,3})([<>]=?)([^\n*_]*?)\1/g, function (match, marker, comparator, body) {
            return marker + comparator.replace(/</g, '&lt;').replace(/>/g, '&gt;') + body + marker;
        });
    }

    function startInlinePipeTablesOnNewLine(content) {
        return content.split('\n').map(function (line) {
            if (isPipeLine(line)) {
                return line;
            }
            var tableStart = line.indexOf(' | ');
            if (tableStart < 0) {
                return line;
            }
            var table = line.substring(tableStart + 1).trim();
            if (!table.startsWith('|') || countPipes(table) < 3) {
                return line;
            }
            var prefix = line.substring(0, tableStart).trim();
            return (prefix ? prefix + '\n\n' : '') + table;
        }).join('\n');
    }

    function splitNumberedHeadingParagraphs(content) {
        return content.replace(/^(#{1,6}\s+(?:[\u4e00-\u9fa5]+|\d+)[\u3001.\uFF0E]\S{2,30}?)[\t ]+(\S.{7,})$/gm, '$1\n\n$2');
    }

    function repairMarkdownTables(content) {
        var lines = content.split('\n');
        var repaired = [];
        var index = 0;

        while (index < lines.length) {
            if (!isPipeLine(lines[index])) {
                repaired.push(lines[index]);
                index++;
                continue;
            }

            var block = [];
            while (index < lines.length && (isPipeLine(lines[index]) || (isEmptyLine(lines[index]) && hasNextPipeLine(lines, index + 1)))) {
                block.push(lines[index]);
                index++;
            }
            if (repaired.length && repaired[repaired.length - 1] !== '') {
                repaired.push('');
            }
            repaired.push(normalizePipeTableBlock(block));
        }

        return repaired.join('\n');
    }

    function normalizePipeTableBlock(block) {
        var firstSeparator = block.findIndex(function (line) {
            return !isEmptyLine(line) && hasSeparatorCell(line);
        });
        if (firstSeparator <= 0) {
            return block.join('\n');
        }
        if (isWellFormedPipeTable(block, firstSeparator)) {
            return block.join('\n');
        }

        var headerCells = [];
        for (var i = 0; i < firstSeparator; i++) {
            if (!isEmptyLine(block[i]) && !isBlankPipeLine(block[i])) {
                headerCells = headerCells.concat(nonSeparatorCells(block[i]));
            }
        }
        if (!headerCells.length) {
            return block.join('\n');
        }

        var columnCount = Math.max(headerCells.length, countSeparatorCells(block, firstSeparator), 1);
        var rows = [];
        var detachedBlocks = [];
        var current = [];
        var dataStart = firstSeparator;

        while (dataStart < block.length && (isEmptyLine(block[dataStart]) || isBlankPipeLine(block[dataStart]) || allSeparatorCells(block[dataStart]))) {
            dataStart++;
        }

        for (var j = dataStart; j < block.length; j++) {
            if (isEmptyLine(block[j])) {
                continue;
            }
            if (isBlankPipeLine(block[j])) {
                flushMarkdownTableRow(rows, current, columnCount);
                current = [];
                continue;
            }
            appendTableCells(current, detachedBlocks, nonSeparatorCells(block[j]), columnCount);
            current = flushCompleteMarkdownRows(rows, current, columnCount);
        }
        flushMarkdownTableRow(rows, current, columnCount);

        var output = [
            formatMarkdownTableRow(padMarkdownCells(headerCells, columnCount)),
            formatMarkdownTableRow(Array.from({length: columnCount}, function () { return '---'; }))
        ];
        rows.forEach(function (row) {
            output.push(formatMarkdownTableRow(padMarkdownCells(row, columnCount)));
        });
        if (detachedBlocks.length) {
            output.push('');
            output = output.concat(detachedBlocks);
        }
        return output.join('\n');
    }

    function isWellFormedPipeTable(block, firstSeparator) {
        if (firstSeparator !== 1 || block.length < 2) {
            return false;
        }
        var headerCells = tableCells(block[0]);
        var separatorCells = tableCells(block[1]);
        if (!headerCells.length || separatorCells.length !== headerCells.length
            || !separatorCells.every(isSeparatorCell)) {
            return false;
        }
        for (var index = 2; index < block.length; index++) {
            if (isEmptyLine(block[index]) || isBlankPipeLine(block[index])
                || tableCells(block[index]).length !== headerCells.length) {
                return false;
            }
        }
        return true;
    }

    function appendTableCells(current, detachedBlocks, cells, columnCount) {
        var available = columnCount - current.length;
        cells.forEach(function (cell) {
            if (available <= 0 && isDetachedBlockCell(cell)) {
                detachedBlocks.push(normalizeDetachedBlockCell(cell));
                return;
            }
            current.push(cell);
            available--;
        });
    }

    function flushCompleteMarkdownRows(rows, cells, columnCount) {
        var current = cells.slice();
        while (current.length >= columnCount) {
            if (current.length > columnCount && current.length < columnCount * 2) {
                flushMarkdownTableRow(rows, current, columnCount);
                return [];
            }
            rows.push(current.splice(0, columnCount));
        }
        return current;
    }

    function flushMarkdownTableRow(rows, cells, columnCount) {
        if (!cells || !cells.length) {
            return;
        }
        var row = cells.slice(0, columnCount);
        if (cells.length > columnCount) {
            row[columnCount - 1] = [row[columnCount - 1]].concat(cells.slice(columnCount)).filter(Boolean).join(' / ');
        }
        rows.push(row);
    }

    function nonSeparatorCells(line) {
        return tableCells(line).filter(function (cell) {
            return !isSeparatorCell(cell);
        });
    }

    function tableCells(line) {
        var trimmed = (line || '').trim();
        if (!trimmed.startsWith('|')) {
            return [];
        }
        var value = trimmed.substring(1);
        if (endsWithUnescapedPipe(value)) {
            value = value.substring(0, value.length - 1);
        }
        var cells = [];
        var cell = '';
        for (var index = 0; index < value.length; index++) {
            var current = value.charAt(index);
            if (current === '\\' && index + 1 < value.length && value.charAt(index + 1) === '|') {
                cell += current + '|';
                index++;
            } else if (current === '|') {
                cells.push(cell.trim());
                cell = '';
            } else {
                cell += current;
            }
        }
        cells.push(cell.trim());
        return cells;
    }

    function endsWithUnescapedPipe(value) {
        if (!value || value.charAt(value.length - 1) !== '|') {
            return false;
        }
        var slashCount = 0;
        for (var index = value.length - 2; index >= 0 && value.charAt(index) === '\\'; index--) {
            slashCount++;
        }
        return slashCount % 2 === 0;
    }

    function isPipeLine(line) {
        return !!line && line.trim().startsWith('|');
    }

    function isEmptyLine(line) {
        return !line || !line.trim();
    }

    function hasNextPipeLine(lines, start) {
        for (var i = start; i < lines.length; i++) {
            if (isEmptyLine(lines[i])) {
                continue;
            }
            return isPipeLine(lines[i]);
        }
        return false;
    }

    function countPipes(value) {
        return (String(value || '').match(/\|/g) || []).length;
    }

    function isBlankPipeLine(line) {
        return !!line && /^\|+$/.test(line.trim());
    }

    function hasSeparatorCell(line) {
        return tableCells(line).some(isSeparatorCell);
    }

    function allSeparatorCells(line) {
        var cells = tableCells(line);
        return cells.length > 0 && cells.every(isSeparatorCell);
    }

    function countSeparatorCells(block, firstSeparator) {
        var count = 0;
        for (var i = firstSeparator; i < block.length; i++) {
            if (isEmptyLine(block[i]) || isBlankPipeLine(block[i])) {
                continue;
            }
            if (!allSeparatorCells(block[i])) {
                break;
            }
            count += tableCells(block[i]).length;
        }
        return count;
    }

    function isSeparatorCell(cell) {
        return /^:?-{3,}:?$/.test((cell || '').trim());
    }

    function isDetachedBlockCell(cell) {
        return /^(>|[-*+]\s+|\d{1,2}\.\s+).+/.test((cell || '').trim());
    }

    function normalizeDetachedBlockCell(cell) {
        return (cell || '').trim();
    }

    function padMarkdownCells(cells, columnCount) {
        var padded = cells.slice();
        while (padded.length < columnCount) {
            padded.push('');
        }
        return padded;
    }

    function formatMarkdownTableRow(cells) {
        return '| ' + cells.map(function (cell) {
            return String(cell || '').trim();
        }).join(' | ') + ' |';
    }

    function escapeHtml(value) {
        return String(value || '')
            .replace(/&/g, '&amp;')
            .replace(/</g, '&lt;')
            .replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;')
            .replace(/'/g, '&#039;');
    }

    function isImageOnly(content) {
        var text = String(content || '').trim(), md = init(), images = 0;
        if (!text || !md || text.indexOf('![') !== 0) return false;
        var valid = md.parse(text, {}).every(function (token) {
            if (token.type === 'paragraph_open' || token.type === 'paragraph_close') return true;
            if (token.type !== 'inline') return false;
            return (token.children || []).every(function (child) {
                if (child.type === 'image') { images++; return true; }
                return child.type === 'softbreak' || child.type === 'hardbreak' ||
                    child.type === 'text' && !child.content.trim();
            });
        });
        return valid && images > 0;
    }

    window.ChatMarkdown = {
        init: init,
        normalize: normalize,
        render: render,
        isImageOnly: isImageOnly
    };
})(window);
