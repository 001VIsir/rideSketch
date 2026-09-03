package org.ridesketch.service;

import org.ridesketch.common.BusinessException;
import org.ridesketch.domain.Roadbook;
import org.springframework.stereotype.Service;

import javax.xml.stream.*;
import java.io.StringWriter;

@Service
public class GpxWriter {
    public String write(Roadbook book) {
        BookLibrary.check(book);
        if (!"westlake".equals(book.provider()) && !"tianditu".equals(book.provider()))
            throw new BusinessException("旧版路线坐标系不兼容，请重新规划后导出");
        var out = new StringWriter();
        try {
            XMLStreamWriter xml = XMLOutputFactory.newFactory().createXMLStreamWriter(out);
            xml.writeStartDocument("UTF-8", "1.0");
            xml.writeStartElement("gpx");
            xml.writeDefaultNamespace("http://www.topografix.com/GPX/1/1");
            xml.writeAttribute("version", "1.1");
            xml.writeAttribute("creator", "RideSketch");
            for (int i = 0; i < book.stops().size(); i++) {
                int index = i == 0 ? 0 : book.legs().get(i - 1).end();
                point(xml, book, index, "wpt");
                text(xml, "name", book.stops().get(i).name());
                xml.writeEndElement();
            }
            xml.writeStartElement("trk");
            text(xml, "name", book.title());
            text(xml, "desc", "© OpenStreetMap contributors (ODbL) · Mapzen terrain");
            xml.writeStartElement("trkseg");
            for (int i = 0; i < book.path().size(); i++) {
                point(xml, book, i, "trkpt");
                xml.writeEndElement();
            }
            xml.writeEndElement();
            xml.writeEndElement();
            xml.writeEndElement();
            xml.writeEndDocument();
            xml.close();
            return out.toString();
        } catch (XMLStreamException e) {
            throw new BusinessException("轨迹导出失败");
        }
    }

    private void point(XMLStreamWriter xml, Roadbook book, int index, String tag) throws XMLStreamException {
        var xy = book.path().get(index);
        xml.writeStartElement(tag);
        xml.writeAttribute("lat", xy.get(1).toString());
        xml.writeAttribute("lon", xy.get(0).toString());
        if (!book.elevations().isEmpty()) text(xml, "ele", book.elevations().get(index).toString());
    }

    private void text(XMLStreamWriter xml, String tag, String value) throws XMLStreamException {
        xml.writeStartElement(tag);
        xml.writeCharacters(value);
        xml.writeEndElement();
    }
}
